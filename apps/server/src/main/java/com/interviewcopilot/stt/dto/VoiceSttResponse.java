package com.interviewcopilot.stt.dto;

/**
 * `/voice/stt` 响应（TASK-085）。
 *
 * @param text              转写文本（用户可编辑后再确认提交）
 * @param language          识别语言（供应商未返回时可为 null）
 * @param durationMs        音频时长（供应商未返回时可为 null）
 * @param persisted         是否按 SAVE 留存策略写入 `voice_utterance`
 * @param utteranceId       写入 `voice_utterance` 的 id（未留存时为 null）
 * @param providerRequestId 供应商请求 id（可选）
 */
public record VoiceSttResponse(
        String text,
        String language,
        Long durationMs,
        boolean persisted,
        Long utteranceId,
        String providerRequestId) {
}
