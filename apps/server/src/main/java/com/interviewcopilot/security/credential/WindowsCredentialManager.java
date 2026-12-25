package com.interviewcopilot.security.credential;

import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.interviewcopilot.common.error.BusinessException;
import com.interviewcopilot.common.error.ErrorCode;

/**
 * 凭据服务默认实现（TASK-015）：Windows Credential Manager + 按 code 分锁。
 *
 * <p>职责边界：
 * <ul>
 *   <li>**只做凭据原子操作**：参数校验、target 构造、加锁、错误码映射、日志脱敏；</li>
 *   <li>不碰数据库：{@code credential_ref}/{@code key_hint} 的写入由 TASK-017 在事务内完成；</li>
 *   <li>不缓存明文：每次 {@link #load(String)} 都从系统凭据管理器读取，用完由调用方丢弃。</li>
 * </ul>
 *
 * <p>并发语义：同一 providerCode 的写/删操作串行执行（按 code 独立锁），
 * 避免"删除与写回交错导致凭据复活"；不同 code 之间不互相阻塞。
 *
 * <p>Bean 注册说明（TASK-016）：本类**不再**是 {@code CredentialService} 的 Spring Bean，
 * 而是由 {@link FallbackCredentialService} 组合使用（它是唯一对外 Bean）。
 */
public class WindowsCredentialManager implements CredentialService {

    private static final Logger log = LoggerFactory.getLogger(WindowsCredentialManager.class);
    /** Key 长度下限（防止把明显错误的输入写进凭据库）。 */
    private static final int MIN_KEY_LENGTH = 8;

    private final SecretStore store;
    /** providerCode → 锁对象；只按需创建，数量与供应商数量同阶。 */
    private final Map<String, Object> locks = new ConcurrentHashMap<>();

    public WindowsCredentialManager() {
        this(new WinCredSecretStore());
    }

    /** 供 {@link FallbackCredentialService} 判断 CredMan 是否可用。 */
    boolean windowsStoreAvailable() {
        return store.available();
    }

    /** 供启动清理任务枚举本产品 target。 */
    java.util.List<String> listTargets() {
        return store.listTargets();
    }

    /** 供启动清理任务直接删除孤儿凭据。 */
    boolean deleteTargetQuietly(String target) {
        try {
            return store.delete(target);
        } catch (RuntimeException error) {
            log.warn("orphan credential delete failed (win32={})", 
                    error instanceof CredentialStoreException storeError ? storeError.win32ErrorCode() : -1);
            return false;
        }
    }

    /** 测试用：注入自定义存储（不接触真实系统凭据）。 */
    WindowsCredentialManager(SecretStore store) {
        this.store = store;
    }

    @Override
    public void save(String providerCode, String apiKey) {
        saveAtTarget(requireTarget(providerCode), apiKey);
    }

    /** 按完整 target 写入（供 AI/STT 两种前缀共用；TASK-084）。 */
    void saveAtTarget(String target, String apiKey) {
        if (!MaskUtil.hasText(apiKey)) {
            throw new BusinessException(ErrorCode.COMMON_VALIDATION_FAILED, "API Key 不能为空");
        }
        String key = apiKey.trim();
        if (key.length() < MIN_KEY_LENGTH) {
            throw new BusinessException(ErrorCode.COMMON_VALIDATION_FAILED, "API Key 长度不合法");
        }
        // 后端不可用（非 Windows / advapi32 加载失败）：按基线 §9.2"禁用保存并提示"处理
        if (!store.available()) {
            log.warn("credential save rejected: backend unavailable");
            throw new BusinessException(
                    ErrorCode.CONFIG_CREDENTIAL_WRITE_FAILED,
                    "当前环境不支持系统凭据存储，无法保存 API Key");
        }

        synchronized (lockFor(target)) {
            try {
                byte[] secret = key.getBytes(StandardCharsets.UTF_8);
                try {
                    store.write(target, MaskUtil.CREDENTIAL_USERNAME, secret);
                } finally {
                    java.util.Arrays.fill(secret, (byte) 0);
                }
                // 只记录 code 与后端，绝不记录 Key 或其片段
                log.info("credential saved (backend={})", store.backend().ref());
            } catch (CredentialStoreException error) {
                log.warn("credential save failed (backend={}, win32={})",
                        store.backend().ref(), error.win32ErrorCode());
                throw new BusinessException(
                        ErrorCode.CONFIG_CREDENTIAL_WRITE_FAILED,
                        "无法写入系统凭据存储，请确认 Windows 凭据管理器可用");
            }
        }
    }

    @Override
    public String load(String providerCode) {
        return loadAtTarget(requireTarget(providerCode));
    }

    /** 按完整 target 读取。 */
    String loadAtTarget(String target) {
        synchronized (lockFor(target)) {
            try {
                byte[] bytes = store.read(target);
                if (bytes == null || bytes.length == 0) {
                    throw new BusinessException(ErrorCode.CONFIG_KEY_UNAVAILABLE, "该供应商尚未配置 API Key");
                }
                try {
                    return new String(bytes, StandardCharsets.UTF_8);
                } finally {
                    java.util.Arrays.fill(bytes, (byte) 0);
                }
            } catch (CredentialStoreException error) {
                if (error.operation() == CredentialStoreException.Operation.READ
                        && error.win32ErrorCode() == -1) {
                    // 后端不可用
                    throw new BusinessException(ErrorCode.CONFIG_KEY_UNAVAILABLE, "系统凭据存储不可用");
                }
                log.warn("credential load failed (win32={})", error.win32ErrorCode());
                throw new BusinessException(ErrorCode.CONFIG_KEY_UNAVAILABLE, "无法读取系统凭据");
            }
        }
    }

    @Override
    public boolean exists(String providerCode) {
        return existsAtTarget(requireTarget(providerCode));
    }

    /** 按完整 target 判断是否存在。 */
    boolean existsAtTarget(String target) {
        synchronized (lockFor(target)) {
            try {
                byte[] bytes = store.read(target);
                boolean present = bytes != null && bytes.length > 0;
                if (bytes != null) {
                    java.util.Arrays.fill(bytes, (byte) 0);
                }
                return present;
            } catch (CredentialStoreException error) {
                // 探测失败按"没有可用凭据"处理，由上层引导用户重新配置
                log.warn("credential probe failed (win32={})", error.win32ErrorCode());
                return false;
            }
        }
    }

    @Override
    public void delete(String providerCode) {
        deleteAtTarget(requireTarget(providerCode));
    }

    /** 按完整 target 删除。 */
    void deleteAtTarget(String target) {
        synchronized (lockFor(target)) {
            try {
                boolean removed = store.delete(target);
                log.info("credential delete (removed={}, backend={})", removed, store.backend().ref());
            } catch (CredentialStoreException error) {
                log.warn("credential delete failed (win32={})", error.win32ErrorCode());
                throw new BusinessException(
                        ErrorCode.CONFIG_CREDENTIAL_DELETE_FAILED,
                        "无法删除系统凭据，请稍后重试或检查系统凭据存储");
            }
        }
    }

    @Override
    public void saveStt(String sttProviderCode, String apiKey) {
        saveAtTarget(requireSttTarget(sttProviderCode), apiKey);
    }

    @Override
    public String loadStt(String sttProviderCode) {
        return loadAtTarget(requireSttTarget(sttProviderCode));
    }

    @Override
    public boolean existsStt(String sttProviderCode) {
        try {
            return existsAtTarget(requireSttTarget(sttProviderCode));
        } catch (RuntimeException error) {
            return false;
        }
    }

    @Override
    public void deleteStt(String sttProviderCode) {
        deleteAtTarget(requireSttTarget(sttProviderCode));
    }

    private static String requireSttTarget(String sttProviderCode) {
        try {
            return MaskUtil.sttTargetFor(sttProviderCode);
        } catch (IllegalArgumentException error) {
            throw new BusinessException(ErrorCode.COMMON_VALIDATION_FAILED, "STT 供应商 code 不合法");
        }
    }

    @Override
    public CredentialBackend backend() {
        return store.backend();
    }

    /** 校验 code 并返回 target；非法 code 抛 400。 */
    private static String requireTarget(String providerCode) {
        try {
            return MaskUtil.targetFor(providerCode);
        } catch (IllegalArgumentException error) {
            throw new BusinessException(ErrorCode.COMMON_VALIDATION_FAILED, "供应商 code 不合法");
        }
    }

    private Object lockFor(String key) {
        return locks.computeIfAbsent(key, value -> new Object());
    }
}
