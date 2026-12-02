package com.interviewcopilot.ai.adapter.model;

import java.util.Map;
import java.util.Objects;

import com.interviewcopilot.ai.adapter.ProviderProtocol;

/**
 * 适配器运行时配置（基线 §8）：供应商行 + 解密后的 Key + 模型参数。
 *
 * <p>**安全约束**：
 * <ul>
 *   <li>{@code apiKey} 只在内存中传递，**不进日志、不进异常、不进 toString**；</li>
 *   <li>{@link #toString()} 对 Key 做掩码（只显示是否配置与末 4 位提示由上层另行处理）；</li>
 *   <li>本对象生命周期应局限于单次请求，请求结束即不再持有引用。</li>
 * </ul>
 *
 * @param providerId   供应商主键
 * @param providerCode 供应商标识（CredMan target 的一部分）
 * @param protocol     协议类型
 * @param baseUrl      API 基址（不带尾部斜杠）
 * @param apiKey       明文 Key（仅内存）
 * @param modelKey     模型标识
 * @param extraHeaders 附加请求头（可能为空）
 * @param temperature  采样温度（可为 {@code null}，由适配器用默认值）
 * @param maxOutputTokens 最大输出（可为 {@code null}）
 */
public record ProviderRuntimeConfig(
        long providerId,
        String providerCode,
        ProviderProtocol protocol,
        String baseUrl,
        String apiKey,
        String modelKey,
        Map<String, String> extraHeaders,
        Double temperature,
        Integer maxOutputTokens) {

    public ProviderRuntimeConfig {
        Objects.requireNonNull(protocol, "protocol");
        extraHeaders = extraHeaders == null ? Map.of() : Map.copyOf(extraHeaders);
    }

    /** 是否配置了 Key（不暴露内容）。 */
    public boolean hasApiKey() {
        return apiKey != null && !apiKey.isBlank();
    }

    /**
     * 安全字符串：**绝不包含 apiKey**。
     *
     * <p>这是防御性设计：即使有人误把本对象打进日志，也不会泄漏密钥。
     */
    @Override
    public String toString() {
        return "ProviderRuntimeConfig[" +
                "providerId=" + providerId +
                ", providerCode=" + providerCode +
                ", protocol=" + protocol +
                ", baseUrl=" + baseUrl +
                ", modelKey=" + modelKey +
                ", apiKey=" + (hasApiKey() ? "****" : "none") +
                ", extraHeaders=" + extraHeaders.keySet() +
                ", temperature=" + temperature +
                ", maxOutputTokens=" + maxOutputTokens +
                ']';
    }
}
