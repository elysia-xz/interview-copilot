package com.interviewcopilot.provider.spi;

/**
 * 远端模型的最小信息（TASK-018）。
 *
 * @param modelKey   上游模型标识（唯一键）
 * @param displayName 上游展示名（缺省时用 modelKey）
 * @param contextWindow     上下文窗口（上游未提供则为 {@code null}）
 * @param maxOutputTokens   最大输出（上游未提供则为 {@code null}）
 */
public record RemoteModelInfo(
        String modelKey,
        String displayName,
        Integer contextWindow,
        Integer maxOutputTokens) {

    public RemoteModelInfo {
        if (modelKey == null || modelKey.isBlank()) {
            throw new IllegalArgumentException("modelKey 不能为空");
        }
    }

    public String effectiveDisplayName() {
        return displayName == null || displayName.isBlank() ? modelKey : displayName;
    }
}
