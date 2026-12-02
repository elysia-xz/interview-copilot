package com.interviewcopilot.security.credential;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;

/**
 * UT-CRED-003：DPAPI 加解密往返、格式版本头、篡改/损坏 blob 的失败路径。
 */
@EnabledOnOs(OS.WINDOWS)
class DpapiFallbackTest {

    @TempDir
    Path tempDir;

    private DpapiFallback store;
    private String target;

    @BeforeEach
    void setUp() {
        store = new DpapiFallback(tempDir.resolve("secrets"));
        assumeTrue(store.available(), "当前环境 DPAPI 不可用，跳过");
        target = MaskUtil.targetFor("dpapi-test");
    }

    @Test
    void roundTripThroughDpapi() {
        byte[] secret = "sk-dpapi-roundtrip-1234".getBytes(java.nio.charset.StandardCharsets.UTF_8);
        store.write(target, MaskUtil.CREDENTIAL_USERNAME, secret);

        byte[] restored = store.read(target);
        assertThat(restored).isEqualTo(secret);
        Arrays.fill(restored, (byte) 0);
    }

    @Test
    void fileStartsWithFormatVersionAndContainsNoPlaintext() throws Exception {
        String plain = "sk-plaintext-must-not-appear-9876";
        store.write(target, MaskUtil.CREDENTIAL_USERNAME, plain.getBytes(java.nio.charset.StandardCharsets.UTF_8));

        Path file = store.fileFor("dpapi-test");
        byte[] raw = Files.readAllBytes(file);

        assertThat(raw.length).isGreaterThan(1);
        assertThat(raw[0]).isEqualTo(DpapiFallback.FORMAT_VERSION);
        // 密文中不得出现明文片段
        assertThat(new String(raw, java.nio.charset.StandardCharsets.ISO_8859_1)).doesNotContain(plain);
    }

    @Test
    void overwriteReplacesPreviousSecret() {
        store.write(target, MaskUtil.CREDENTIAL_USERNAME, "sk-first-key-0001".getBytes());
        store.write(target, MaskUtil.CREDENTIAL_USERNAME, "sk-second-key-0002".getBytes());

        byte[] restored = store.read(target);
        assertThat(new String(restored, java.nio.charset.StandardCharsets.UTF_8))
                .isEqualTo("sk-second-key-0002");
        Arrays.fill(restored, (byte) 0);
    }

    @Test
    void deleteRemovesFileAndIsIdempotent() {
        store.write(target, MaskUtil.CREDENTIAL_USERNAME, "sk-delete-me-0003".getBytes());
        assertThat(store.exists("dpapi-test")).isTrue();

        assertThat(store.delete(target)).isTrue();
        assertThat(store.exists("dpapi-test")).isFalse();
        assertThat(store.delete(target)).as("再次删除应返回 false 而非抛错").isFalse();
    }

    @Test
    void missingFileReadsAsNull() {
        assertThat(store.read(target)).isNull();
    }

    @Test
    void corruptedBlobFailsWithoutLeakingPlaintext() throws Exception {
        store.write(target, MaskUtil.CREDENTIAL_USERNAME, "sk-corrupt-me-0004".getBytes());
        Path file = store.fileFor("dpapi-test");
        byte[] raw = Files.readAllBytes(file);
        // 破坏 DPAPI blob 主体
        Arrays.fill(raw, 1, raw.length, (byte) 0x7F);
        Files.write(file, raw);

        assertThatThrownBy(() -> store.read(target))
                .isInstanceOf(CredentialStoreException.class)
                .satisfies(error -> assertThat(((CredentialStoreException) error).operation())
                        .isEqualTo(CredentialStoreException.Operation.READ))
                .hasMessageNotContaining("sk-corrupt-me");
    }

    @Test
    void unsupportedFormatVersionRejected() throws Exception {
        store.write(target, MaskUtil.CREDENTIAL_USERNAME, "sk-version-me-0005".getBytes());
        Path file = store.fileFor("dpapi-test");
        byte[] raw = Files.readAllBytes(file);
        raw[0] = 0x09; // 未知版本
        Files.write(file, raw);

        assertThatThrownBy(() -> store.read(target))
                .isInstanceOf(CredentialStoreException.class)
                .hasMessageContaining("格式");
    }

    @Test
    void emptyFileRejected() throws Exception {
        Path file = store.fileFor("dpapi-test");
        Files.createDirectories(file.getParent());
        Files.write(file, new byte[] { 0x01 }); // 只有版本头、无 blob

        assertThatThrownBy(() -> store.read(target))
                .isInstanceOf(CredentialStoreException.class);
    }

    @Test
    void rejectsForeignTarget() {
        assertThatThrownBy(() -> store.read("OtherApp:secret"))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void backendIsDpapi() {
        assertThat(store.backend()).isEqualTo(CredentialBackend.DPAPI_FILE);
    }
}
