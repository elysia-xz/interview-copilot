package com.interviewcopilot.security.credential;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Arrays;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.sun.jna.platform.win32.Crypt32Util;

/**
 * DPAPI 用户级加密文件存储（TASK-016，基线 §9.2 / ADR-019）。
 *
 * <p>文件格式（便于未来迁移与版本演进）：
 * <pre>
 *   byte 0        : 格式版本（当前 0x01）
 *   byte 1..n     : CryptProtectData 输出的 blob
 * </pre>
 *
 * <p>安全属性：
 * <ul>
 *   <li>DPAPI 用户级加密：**只有同一 Windows 用户**能解密；拷贝到其他用户/机器会解密失败；</li>
 *   <li>文件内容不含明文，也不含可用于离线爆破的派生信息；</li>
 *   <li>写入用"临时文件 + 原子移动"，避免半写入导致文件损坏；</li>
 *   <li>读取失败（版本不符/解密失败/损坏）统一抛 {@link CredentialStoreException}，
 *       由上层映射为 {@code CONFIG_KEY_UNAVAILABLE}，**不泄漏底层细节到响应**。</li>
 * </ul>
 */
public class DpapiFallback implements SecretStore {

    static final byte FORMAT_VERSION = 0x01;

    private static final Logger log = LoggerFactory.getLogger(DpapiFallback.class);

    private final Path secretsDir;
    private final boolean available;

    public DpapiFallback(Path secretsDir) {
        this.secretsDir = secretsDir;
        this.available = detectAvailability();
    }

    private boolean detectAvailability() {
        try {
            // DPAPI 仅在 Windows 可用；触发一次类加载以尽早发现缺失
            Class.forName("com.sun.jna.platform.win32.Crypt32Util");
            return System.getProperty("os.name", "").toLowerCase().contains("win");
        } catch (ClassNotFoundException | UnsatisfiedLinkError | NoClassDefFoundError error) {
            return false;
        }
    }

    @Override
    public boolean available() {
        return available;
    }

    @Override
    public CredentialBackend backend() {
        return available ? CredentialBackend.DPAPI_FILE : CredentialBackend.UNAVAILABLE;
    }

    /** 某个 provider 的密文文件路径。 */
    public Path fileFor(String providerCode) {
        return secretsDir.resolve(providerCode + ".bin");
    }

    /** 是否存在该 provider 的降级密文文件（不尝试解密）。 */
    public boolean exists(String providerCode) {
        return Files.exists(fileFor(providerCode));
    }

    /** STT 供应商凭据文件（单独子目录，避免与 AI 供应商 code 重名时文件互相覆盖）。 */
    public Path sttFileFor(String sttProviderCode) {
        return secretsDir.resolve("stt").resolve(sttProviderCode + ".bin");
    }

    /** 按任意支持的 target 判断是否存在（不尝试解密）。 */
    public boolean existsTarget(String target) {
        return Files.exists(fileForTarget(target));
    }

    private Path fileForTarget(String target) {
        if (target != null && target.startsWith(MaskUtil.STT_TARGET_PREFIX)) {
            return sttFileFor(extractProviderCode(target));
        }
        return fileFor(extractProviderCode(target));
    }

    @Override
    public byte[] read(String target) {
        String providerCode = extractProviderCode(target);
        Path file = fileForTarget(target);
        if (!Files.exists(file)) {
            return null;
        }
        try {
            byte[] raw = Files.readAllBytes(file);
            if (raw.length < 2) {
                throw corrupted();
            }
            if (raw[0] != FORMAT_VERSION) {
                throw corrupted();
            }
            byte[] blob = Arrays.copyOfRange(raw, 1, raw.length);
            return Crypt32Util.cryptUnprotectData(blob);
        } catch (CredentialStoreException error) {
            throw error;
        } catch (IOException | RuntimeException error) {
            // 解密失败最常见原因：文件被复制到其他用户/机器（DPAPI 用户级）
            log.warn("dpapi read failed: {}", error.getClass().getSimpleName());
            throw new CredentialStoreException(
                    CredentialStoreException.Operation.READ, -1,
                    "DPAPI 文件解密失败（可能由其他 Windows 用户加密或文件损坏）", error);
        }
    }

    @Override
    public void write(String target, String username, byte[] secret) {
        if (!available) {
            throw new CredentialStoreException(
                    CredentialStoreException.Operation.WRITE, -1, "当前环境不支持 DPAPI", null);
        }
        String providerCode = extractProviderCode(target);
        byte[] copy = secret == null ? new byte[0] : secret.clone();
        try {
            byte[] blob = Crypt32Util.cryptProtectData(copy);
            byte[] payload = new byte[blob.length + 1];
            payload[0] = FORMAT_VERSION;
            System.arraycopy(blob, 0, payload, 1, blob.length);

            Path file = fileForTarget(target);
            Path parent = file.getParent();
            Files.createDirectories(parent == null ? secretsDir : parent);
            Path temp = Files.createTempFile(parent == null ? secretsDir : parent, providerCode + "-", ".tmp");
            Files.write(temp, payload);
            try {
                Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING,
                        StandardCopyOption.ATOMIC_MOVE);
            } catch (IOException atomicFailure) {
                Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING);
            }
            Arrays.fill(payload, (byte) 0);
            Arrays.fill(blob, (byte) 0);
        } catch (IOException | RuntimeException error) {
            if (error instanceof CredentialStoreException credentialError) {
                throw credentialError;
            }
            log.warn("dpapi write failed: {}", error.getClass().getSimpleName());
            throw new CredentialStoreException(
                    CredentialStoreException.Operation.WRITE, -1, "DPAPI 文件写入失败", error);
        } finally {
            Arrays.fill(copy, (byte) 0);
        }
    }

    @Override
    public boolean delete(String target) {
        try {
            return Files.deleteIfExists(fileForTarget(target));
        } catch (IOException error) {
            throw new CredentialStoreException(
                    CredentialStoreException.Operation.DELETE, -1, "DPAPI 文件删除失败", error);
        }
    }

    /**
     * 从 CredMan target 反推 provider code（两种后端共用同一 target 命名规则）。
     * 支持 AI 供应商前缀与 STT 供应商前缀（V0.2 TASK-084）。
     */
    static String extractProviderCode(String target) {
        if (target == null) {
            throw new IllegalArgumentException("非法的 target");
        }
        String rawCode;
        if (target.startsWith(MaskUtil.STT_TARGET_PREFIX)) {
            rawCode = target.substring(MaskUtil.STT_TARGET_PREFIX.length());
        } else if (target.startsWith(MaskUtil.TARGET_PREFIX)) {
            rawCode = target.substring(MaskUtil.TARGET_PREFIX.length());
        } else {
            throw new IllegalArgumentException("非法的 target");
        }
        if (!MaskUtil.isValidProviderCode(rawCode)) {
            throw new IllegalArgumentException("非法的 provider code");
        }
        return rawCode;
    }

    private static CredentialStoreException corrupted() {
        return new CredentialStoreException(
                CredentialStoreException.Operation.READ, -1, "DPAPI 文件格式不正确或已损坏", null);
    }
}
