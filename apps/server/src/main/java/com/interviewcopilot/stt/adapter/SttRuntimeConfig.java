package com.interviewcopilot.stt.adapter;

/** STT 调用期配置（只在内存使用；apiKey 用完丢弃，不得记录到日志）。 */
public record SttRuntimeConfig(String baseUrl, String apiKey, String language) {

    @Override
    public String toString() {
        return "SttRuntimeConfig[baseUrl=" + baseUrl + ", language=" + language + "]";
    }
}
