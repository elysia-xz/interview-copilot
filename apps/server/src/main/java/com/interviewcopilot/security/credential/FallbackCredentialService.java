package com.interviewcopilot.security.credential;

import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Service;

import com.interviewcopilot.common.error.BusinessException;
import com.interviewcopilot.common.error.ErrorCode;

/**
 * 凭据服务总入口（TASK-016；TASK-084 增加 STT 供应商凭据前缀）。
 *
 * <p>路由规则：
 * <ol>
 *   <li>CredMan 可用 → 始终走 CredMan；</li>
 *   <li>CredMan 不可用且调用方未确认降级 → 拒绝保存（{@code CONFIG_CREDENTIAL_WRITE_FAILED}），
 *       绝不静默降级（ADR-019）；</li>
 *   <li>CredMan 不可用且已确认且配置允许 → 写 DPAPI 文件；</li>
 *   <li>读取时先试 CredMan（若可用），再试 DPAPI 文件（兼容"上次是降级保存"的数据）。</li>
 * </ol>
 *
 * <p>**前缀隔离**：AI 供应商使用 {@code InterviewCopilot:ai-provider:<code>}，
 * STT 供应商使用 {@code InterviewCopilot:stt-provider:<code>}（ADR-025）。
 * 两套凭据互不覆盖：同一 code 可同时存在于两套前缀（DPAPI 文件也分目录存放）；
 * 孤儿清理仅枚举 ai-provider 前缀，不会误删 STT 凭据。
 *
 * <p>标 {@link Primary}：{@link WindowsCredentialManager} 也实现了 {@link CredentialService}，
 * 但对外只应注入本类（统一的降级/迁移入口）。
 */
@Service
@Primary
public class FallbackCredentialService implements CredentialService {

    private static final Logger log = LoggerFactory.getLogger(FallbackCredentialService.class);

    private final WindowsCredentialManager windowsBackend;
    private final DpapiFallback dpapiFallback;
    private final boolean dpapiFallbackEnabled;
    /** 诊断/验收开关：强制视 CredMan 为不可用（不改变生产默认行为）。 */
    private final boolean forceWindowsUnavailable;
    private final Map<String, Object> locks = new ConcurrentHashMap<>();

    @Autowired
    public FallbackCredentialService(
            WindowsCredentialManager windowsBackend,
            @Value("${app.security.credential.dpapi-fallback-enabled:false}") boolean dpapiFallbackEnabled,
            @Value("${app.security.credential.force-windows-unavailable:false}") boolean forceWindowsUnavailable,
            @Value("${app.security.credential.secrets-dir:${app.data-dir}/secrets}") String secretsDir) {
        this.windowsBackend = windowsBackend;
        this.dpapiFallbackEnabled = dpapiFallbackEnabled;
        this.forceWindowsUnavailable = forceWindowsUnavailable;
        this.dpapiFallback = new DpapiFallback(Path.of(secretsDir));
    }

    /** 测试用：注入自定义后端。 */
    FallbackCredentialService(
            WindowsCredentialManager windowsBackend,
            DpapiFallback dpapiFallback,
            boolean dpapiFallbackEnabled) {
        this.windowsBackend = windowsBackend;
        this.dpapiFallback = dpapiFallback;
        this.dpapiFallbackEnabled = dpapiFallbackEnabled;
        this.forceWindowsUnavailable = false;
    }

    private boolean credManAvailable() {
        if (forceWindowsUnavailable) {
            return false;
        }
        return windowsBackend.backend() == CredentialBackend.WINDOWS_CREDENTIAL_MANAGER;
    }

    // ---------- AI 供应商（原语义，保持完全兼容） ----------

    @Override
    public void save(String providerCode, String apiKey, CredentialSaveOptions options) {
        saveTarget(MaskUtil.targetFor(providerCode), apiKey, options);
    }

    @Override
    public String load(String providerCode) {
        return loadTarget(MaskUtil.targetFor(providerCode), "该供应商尚未配置 API Key");
    }

    @Override
    public boolean exists(String providerCode) {
        return existsTarget(MaskUtil.targetFor(providerCode));
    }

    @Override
    public void delete(String providerCode) {
        deleteTarget(MaskUtil.targetFor(providerCode));
    }

    // ---------- STT 供应商（TASK-084，独立前缀） ----------

    @Override
    public void saveStt(String sttProviderCode, String apiKey) {
        saveTarget(MaskUtil.sttTargetFor(sttProviderCode), apiKey, CredentialSaveOptions.defaultDeny());
    }

    @Override
    public String loadStt(String sttProviderCode) {
        return loadTarget(MaskUtil.sttTargetFor(sttProviderCode), "该 STT 供应商尚未配置 API Key");
    }

    @Override
    public boolean existsStt(String sttProviderCode) {
        try {
            return existsTarget(MaskUtil.sttTargetFor(sttProviderCode));
        } catch (IllegalArgumentException error) {
            return false;
        }
    }

    @Override
    public void deleteStt(String sttProviderCode) {
        deleteTarget(MaskUtil.sttTargetFor(sttProviderCode));
    }

    // ---------- 内部：target 级实现 ----------

    private void saveTarget(String target, String apiKey, CredentialSaveOptions options) {
        boolean allowFallback = options != null && options.allowDpapiFallback();

        if (credManAvailable()) {
            try {
                windowsBackend.saveAtTarget(target, apiKey);
                return;
            } catch (BusinessException error) {
                // CredMan 存在但写入失败：仅当用户已确认且配置允许时才降级
                if (!allowFallback || !dpapiFallbackEnabled || !dpapiFallback.available()) {
                    throw error;
                }
                log.warn("credman write failed, falling back to dpapi (user confirmed)");
                saveToDpapi(target, apiKey);
                return;
            }
        }

        // CredMan 不可用
        if (!allowFallback) {
            throw new BusinessException(
                    ErrorCode.CONFIG_CREDENTIAL_WRITE_FAILED,
                    "系统凭据管理器不可用。如确需保存，请确认接受降级为 DPAPI 本地加密文件存储");
        }
        if (!dpapiFallbackEnabled) {
            throw new BusinessException(
                    ErrorCode.CONFIG_CREDENTIAL_WRITE_FAILED,
                    "系统凭据管理器不可用，且当前配置未启用 DPAPI 降级存储");
        }
        if (!dpapiFallback.available()) {
            throw new BusinessException(
                    ErrorCode.CONFIG_CREDENTIAL_WRITE_FAILED,
                    "系统凭据管理器与 DPAPI 存储均不可用，无法保存 API Key");
        }
        saveToDpapi(target, apiKey);
    }

    private void saveToDpapi(String target, String apiKey) {
        byte[] secret = apiKey.trim().getBytes(StandardCharsets.UTF_8);
        synchronized (lockFor(target)) {
            try {
                dpapiFallback.write(target, MaskUtil.CREDENTIAL_USERNAME, secret);
            } catch (CredentialStoreException error) {
                log.warn("dpapi save failed: {}", error.getMessage());
                throw new BusinessException(
                        ErrorCode.CONFIG_CREDENTIAL_WRITE_FAILED, "DPAPI 降级存储写入失败");
            } finally {
                java.util.Arrays.fill(secret, (byte) 0);
            }
        }
        log.info("credential saved with dpapi fallback (degraded)");
    }

    private String loadTarget(String target, String missingMessage) {
        synchronized (lockFor(target)) {
            if (credManAvailable()) {
                try {
                    byte[] bytes = readFromWindows(target);
                    if (bytes != null && bytes.length > 0) {
                        try {
                            return new String(bytes, StandardCharsets.UTF_8);
                        } finally {
                            java.util.Arrays.fill(bytes, (byte) 0);
                        }
                    }
                } catch (BusinessException error) {
                    // CredMan 读取失败时不立即放弃：可能此前是降级保存
                    log.debug("credman read failed, checking dpapi fallback");
                }
            }
            byte[] bytes = readFromDpapi(target);
            if (bytes == null || bytes.length == 0) {
                throw new BusinessException(ErrorCode.CONFIG_KEY_UNAVAILABLE, missingMessage);
            }
            try {
                return new String(bytes, StandardCharsets.UTF_8);
            } finally {
                java.util.Arrays.fill(bytes, (byte) 0);
            }
        }
    }

    private byte[] readFromWindows(String target) {
        if (!windowsBackend.existsAtTarget(target)) {
            return null;
        }
        try {
            return windowsBackend.loadAtTarget(target).getBytes(StandardCharsets.UTF_8);
        } catch (BusinessException error) {
            return null;
        }
    }

    private byte[] readFromDpapi(String target) {
        try {
            return dpapiFallback.read(target);
        } catch (CredentialStoreException error) {
            log.warn("dpapi read failed: {}", error.getMessage());
            throw new BusinessException(
                    ErrorCode.CONFIG_KEY_UNAVAILABLE,
                    "本地加密凭据无法解密（可能由其他 Windows 用户加密或文件已损坏），请重新填写 API Key");
        }
    }

    private boolean existsTarget(String target) {
        if (credManAvailable()) {
            try {
                if (windowsBackend.existsAtTarget(target)) {
                    return true;
                }
            } catch (BusinessException ignored) {
                // 继续检查降级存储
            }
        }
        try {
            byte[] bytes = dpapiFallback.read(target);
            boolean present = bytes != null && bytes.length > 0;
            if (bytes != null) {
                java.util.Arrays.fill(bytes, (byte) 0);
            }
            return present;
        } catch (CredentialStoreException error) {
            return false;
        }
    }

    private void deleteTarget(String target) {
        synchronized (lockFor(target)) {
            // 两处都尝试删除，保证"删除即彻底"
            if (credManAvailable()) {
                try {
                    windowsBackend.deleteAtTarget(target);
                } catch (BusinessException error) {
                    if (dpapiFallback.existsTarget(target)) {
                        throw error;
                    }
                }
            }
            try {
                dpapiFallback.delete(target);
            } catch (CredentialStoreException error) {
                throw new BusinessException(
                        ErrorCode.CONFIG_CREDENTIAL_DELETE_FAILED, "DPAPI 文件删除失败");
            }
        }
    }

    @Override
    public CredentialBackend backend() {
        if (credManAvailable()) {
            return CredentialBackend.WINDOWS_CREDENTIAL_MANAGER;
        }
        if (dpapiFallbackEnabled && dpapiFallback.available()) {
            return CredentialBackend.DPAPI_FILE;
        }
        return CredentialBackend.UNAVAILABLE;
    }

    @Override
    public CredentialBackendState state() {
        return new CredentialBackendState(
                credManAvailable(), dpapiFallbackEnabled, backend());
    }

    @Override
    public boolean migrateToCredentialManager(String providerCode) {
        String target = MaskUtil.targetFor(providerCode);
        if (!credManAvailable()) {
            log.info("migrate skipped: windows credential manager unavailable");
            return false;
        }
        byte[] bytes;
        try {
            bytes = dpapiFallback.read(target);
        } catch (CredentialStoreException error) {
            log.warn("migrate aborted: dpapi read failed");
            return false;
        }
        if (bytes == null || bytes.length == 0) {
            return false; // 无降级数据，无需迁移
        }
        String apiKey;
        try {
            apiKey = new String(bytes, StandardCharsets.UTF_8);
        } finally {
            java.util.Arrays.fill(bytes, (byte) 0);
        }
        synchronized (lockFor(target)) {
            try {
                windowsBackend.saveAtTarget(target, apiKey);
            } catch (BusinessException error) {
                log.warn("migrate aborted: credman write failed; dpapi file kept");
                return false;
            }
            // 只有 CredMan 写入成功后才删除 .bin；失败则保持原状
            try {
                dpapiFallback.delete(target);
            } catch (CredentialStoreException error) {
                log.warn("migrate partially done: credman written but dpapi file remains");
            }
        }
        log.info("credential migrated back to windows credential manager");
        return true;
    }

    private Object lockFor(String target) {
        return locks.computeIfAbsent(target, value -> new Object());
    }
}
