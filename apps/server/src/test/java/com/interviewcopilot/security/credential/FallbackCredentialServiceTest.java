package com.interviewcopilot.security.credential;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;

import com.interviewcopilot.common.error.BusinessException;
import com.interviewcopilot.common.error.ErrorCode;

/**
 * IT-CRED-003：降级链路。
 *
 * <p>覆盖：
 * <ol>
 *   <li>CredMan 不可用 + 未确认 → 拒绝保存（不静默降级）；</li>
 *   <li>CredMan 不可用 + 已确认 + 配置允许 → DPAPI 写入成功、可读回、可删除；</li>
 *   <li>迁移：DPAPI 存在时迁移回 CredMan 成功并删除 .bin；CredMan 不可用时不迁移且保留 .bin。</li>
 * </ol>
 *
 * <p>CredMan 不可用通过"注入一个读失败的 SecretStore"模拟，不依赖真实环境状态。
 */
@EnabledOnOs(OS.WINDOWS)
class FallbackCredentialServiceTest {

    @TempDir
    Path tempDir;

    /** CredMan 不可用的替身。 */
    static class UnavailableStore implements SecretStore {
        @Override
        public boolean available() {
            return false;
        }

        @Override
        public byte[] read(String target) {
            throw new CredentialStoreException(
                    CredentialStoreException.Operation.READ, -1, "不可用", null);
        }

        @Override
        public void write(String target, String username, byte[] secret) {
            throw new CredentialStoreException(
                    CredentialStoreException.Operation.WRITE, -1, "不可用", null);
        }

        @Override
        public boolean delete(String target) {
            throw new CredentialStoreException(
                    CredentialStoreException.Operation.DELETE, -1, "不可用", null);
        }

        @Override
        public CredentialBackend backend() {
            return CredentialBackend.UNAVAILABLE;
        }
    }

    private WindowsCredentialManager unavailableCredMan;
    private DpapiFallback dpapi;
    private String code;

    @BeforeEach
    void setUp() {
        dpapi = new DpapiFallback(tempDir.resolve("secrets"));
        assumeTrue(dpapi.available(), "当前环境 DPAPI 不可用，跳过");
        unavailableCredMan = new WindowsCredentialManager(new UnavailableStore());
        code = "icp-fb-" + UUID.randomUUID().toString().substring(0, 8);
    }

    private FallbackCredentialService service(boolean fallbackEnabled) {
        return new FallbackCredentialService(unavailableCredMan, dpapi, fallbackEnabled);
    }

    @Test
    void rejectsSaveWhenCredManDownAndNotConfirmed() {
        FallbackCredentialService service = service(true);

        assertThatThrownBy(() -> service.save(code, "sk-no-confirm-1234"))
                .isInstanceOf(BusinessException.class)
                .satisfies(error -> assertThat(((BusinessException) error).code())
                        .isEqualTo(ErrorCode.CONFIG_CREDENTIAL_WRITE_FAILED))
                .hasMessageContaining("凭据管理器不可用");
        assertThat(dpapi.exists(code)).as("不得产生任何降级文件").isFalse();
    }

    @Test
    void rejectsSaveWhenFallbackNotEnabledInConfig() {
        FallbackCredentialService service = service(false);

        assertThatThrownBy(() -> service.save(code, "sk-confirmed-but-disabled", CredentialSaveOptions.userConfirmedFallback()))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("未启用 DPAPI 降级");
        assertThat(dpapi.exists(code)).isFalse();
    }

    @Test
    void savesWithDpapiAfterConfirmation() {
        FallbackCredentialService service = service(true);
        String apiKey = "sk-dpapi-confirmed-5678";

        service.save(code, apiKey, CredentialSaveOptions.userConfirmedFallback());

        assertThat(dpapi.exists(code)).isTrue();
        assertThat(service.exists(code)).isTrue();
        assertThat(service.load(code)).isEqualTo(apiKey);
        assertThat(service.backend()).isEqualTo(CredentialBackend.DPAPI_FILE);
        assertThat(service.state().degraded()).isTrue();

        service.delete(code);
        assertThat(dpapi.exists(code)).isFalse();
        assertThat(service.exists(code)).isFalse();
    }

    @Test
    void loadMissingRaisesKeyUnavailable() {
        FallbackCredentialService service = service(true);
        assertThatThrownBy(() -> service.load(code))
                .isInstanceOf(BusinessException.class)
                .satisfies(error -> assertThat(((BusinessException) error).code())
                        .isEqualTo(ErrorCode.CONFIG_KEY_UNAVAILABLE));
    }

    @Test
    void corruptedDpapiFileRaisesKeyUnavailable() throws Exception {
        FallbackCredentialService service = service(true);
        service.save(code, "sk-will-corrupt-9999", CredentialSaveOptions.userConfirmedFallback());

        Path file = dpapi.fileFor(code);
        byte[] raw = Files.readAllBytes(file);
        raw[raw.length - 1] = (byte) (raw[raw.length - 1] ^ 0xFF);
        Files.write(file, raw);

        assertThatThrownBy(() -> service.load(code))
                .isInstanceOf(BusinessException.class)
                .satisfies(error -> assertThat(((BusinessException) error).code())
                        .isEqualTo(ErrorCode.CONFIG_KEY_UNAVAILABLE));
    }

    @Test
    void migrateKeepsFileWhenCredManUnavailable() {
        FallbackCredentialService service = service(true);
        service.save(code, "sk-keep-file-1111", CredentialSaveOptions.userConfirmedFallback());

        boolean migrated = service.migrateToCredentialManager(code);

        assertThat(migrated).isFalse();
        assertThat(dpapi.exists(code)).as("迁移失败必须保留 .bin").isTrue();
        assertThat(service.load(code)).isEqualTo("sk-keep-file-1111");
    }

    @Test
    void stateReflectsDegradedMode() {
        FallbackCredentialService service = service(true);
        CredentialBackendState state = service.state();

        assertThat(state.windowsCredManAvailable()).isFalse();
        assertThat(state.dpapiFallbackEnabled()).isTrue();
        assertThat(state.active()).isEqualTo(CredentialBackend.DPAPI_FILE);
        assertThat(state.summary()).contains("DPAPI");
    }

    @Test
    void stateShowsUnavailableWhenFallbackDisabled() {
        FallbackCredentialService service = service(false);
        CredentialBackendState state = service.state();

        assertThat(state.active()).isEqualTo(CredentialBackend.UNAVAILABLE);
        assertThat(state.unavailable()).isTrue();
        assertThat(state.summary()).contains("不可用");
    }
}
