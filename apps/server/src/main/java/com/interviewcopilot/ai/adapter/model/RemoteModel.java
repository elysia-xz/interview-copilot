package com.interviewcopilot.ai.adapter.model;

/**
 * 远端模型（适配器视角，基线 §8）。
 *
 * <p>与 {@code provider.spi.RemoteModelInfo} 的区别：本类型属于 AI 层，
 * 由 TASK-020–022 的适配器返回；TASK-023 负责桥接到 provider 层（模型同步）。
 *
 * @param modelKey        上游模型标识
 * @param displayName     上游展示名（缺省时用 modelKey）
 * @param contextWindow   上下文窗口（未知为 {@code null}）
 * @param maxOutputTokens 最大输出（未知为 {@code null}）
 */
public record RemoteModel(
        String modelKey, String displayName, Integer contextWindow, Integer maxOutputTokens) {

    public RemoteModel {
        if (modelKey == null || modelKey.isBlank()) {
            throw new IllegalArgumentException("modelKey 不能为空");
        }
        if (displayName == null || displayName.isBlank()) {
            displayName = modelKey;
        }
    }

    public static RemoteModel of(String modelKey) {
        return new RemoteModel(modelKey, modelKey, null, null);
    }
}
