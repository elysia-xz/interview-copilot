package com.interviewcopilot.ai.adapter;

/**
 * 供应商协议类型（基线 §8）。
 *
 * <p>与 {@code ai_provider.protocol} 的 CHECK 约束一一对应。
 */
public enum ProviderProtocol {

    OPENAI_COMPATIBLE,
    ANTHROPIC,
    GEMINI;

    /** 解析协议字符串；未知返回 {@code null}（由调用方决定如何报错）。 */
    public static ProviderProtocol fromCode(String code) {
        if (code == null) {
            return null;
        }
        for (ProviderProtocol protocol : values()) {
            if (protocol.name().equalsIgnoreCase(code.trim())) {
                return protocol;
            }
        }
        return null;
    }
}
