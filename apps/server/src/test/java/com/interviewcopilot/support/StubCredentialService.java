package com.interviewcopilot.support;

import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

import com.interviewcopilot.common.error.BusinessException;
import com.interviewcopilot.common.error.ErrorCode;
import com.interviewcopilot.security.credential.CredentialBackend;
import com.interviewcopilot.security.credential.CredentialSaveOptions;
import com.interviewcopilot.security.credential.CredentialService;

/**
 * 测试用凭据服务替身（TASK-023/024 端点测试）。
 *
 * <p>**为什么需要它**：端点测试要验证的是"编排与错误映射"，不是凭据存储。
 * 若使用真实 Windows CredMan，会与 {@code CredentialOrphanCleaner}（删除数据库中不存在的
 * 供应商凭据）产生跨测试类干扰，导致偶发的 {@code CONFIG_KEY_UNAVAILABLE}；
 * 而 {@code @MockBean} 会让 {@code state()} 返回 null，使启动自检 NPE。
 *
 * <p>因此提供一个实现全部接口方法的内存版替身：行为确定、无外部状态、可显式"屏蔽"某个
 * 供应商以模拟未配置 Key。凭据真实读写由 TASK-015/016 的专项测试覆盖。
 */
public class StubCredentialService implements CredentialService {

    private final Map<String, String> store = new ConcurrentHashMap<>();
    private final Set<String> blocked = ConcurrentHashMap.newKeySet();

    @Override
    public void save(String providerCode, String apiKey) {
        save(providerCode, apiKey, CredentialSaveOptions.defaultDeny());
    }

    @Override
    public void save(String providerCode, String apiKey, CredentialSaveOptions options) {
        if (providerCode == null || providerCode.isBlank()) {
            throw new BusinessException(ErrorCode.COMMON_VALIDATION_FAILED, "providerCode 不能为空");
        }
        store.put(providerCode, apiKey);
    }

    @Override
    public String load(String providerCode) {
        String value = store.get(providerCode);
        if (value == null || blocked.contains(providerCode)) {
            throw new BusinessException(ErrorCode.CONFIG_KEY_UNAVAILABLE, "该供应商尚未配置 API Key");
        }
        return value;
    }

    @Override
    public boolean exists(String providerCode) {
        return providerCode != null && store.containsKey(providerCode) && !blocked.contains(providerCode);
    }

    @Override
    public void delete(String providerCode) {
        store.remove(providerCode);
        blocked.remove(providerCode);
    }

    // ---- STT 凭据（TASK-084）：用独立 key 空间模拟前缀隔离 ----

    private static String sttKey(String sttProviderCode) {
        return "stt:" + sttProviderCode;
    }

    @Override
    public void saveStt(String sttProviderCode, String apiKey) {
        if (sttProviderCode == null || sttProviderCode.isBlank()) {
            throw new BusinessException(ErrorCode.COMMON_VALIDATION_FAILED, "sttProviderCode 不能为空");
        }
        store.put(sttKey(sttProviderCode), apiKey);
    }

    @Override
    public String loadStt(String sttProviderCode) {
        String value = store.get(sttKey(sttProviderCode));
        if (value == null || blocked.contains(sttKey(sttProviderCode))) {
            throw new BusinessException(ErrorCode.CONFIG_KEY_UNAVAILABLE, "该 STT 供应商尚未配置 API Key");
        }
        return value;
    }

    @Override
    public boolean existsStt(String sttProviderCode) {
        return sttProviderCode != null && store.containsKey(sttKey(sttProviderCode))
                && !blocked.contains(sttKey(sttProviderCode));
    }

    @Override
    public void deleteStt(String sttProviderCode) {
        store.remove(sttKey(sttProviderCode));
        blocked.remove(sttKey(sttProviderCode));
    }

    @Override
    public CredentialBackend backend() {
        return CredentialBackend.WINDOWS_CREDENTIAL_MANAGER;
    }

    /** 模拟"未配置 Key"：让该供应商的 load/exists 失败。 */
    public void block(String providerCode) {
        blocked.add(providerCode);
    }

    /** 预置一个可用 Key（绕过 save 的校验，便于测试）。 */
    public void put(String providerCode, String apiKey) {
        store.put(providerCode, apiKey);
    }

    public void reset() {
        store.clear();
        blocked.clear();
    }

    @TestConfiguration
    public static class Config {

        /**
         * 用**同名 Bean** 覆盖生产实现（{@code FallbackCredentialService}），
         * 需要测试上下文开启 {@code spring.main.allow-bean-definition-overriding=true}。
         * 同时标注 @Primary：覆盖后原主实现的 @Primary 一并消失，需由本 Bean 承担，
         * 否则容器里另一个 CredentialService Bean 会造成注入歧义。
         */
        @Bean("fallbackCredentialService")
        @Primary
        public StubCredentialService stubCredentialService() {
            return new StubCredentialService();
        }
    }
}
