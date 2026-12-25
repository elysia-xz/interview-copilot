package com.interviewcopilot.stt.adapter;

/**
 * STT 转写结果（ADR-025）。
 *
 * @param text              转写文本（可为空串，表示未识别到语音）
 * @param language          识别语言（供应商未返回时为 null）
 * @param durationMs        音频时长（供应商未返回时为 null）
 * @param providerRequestId 供应商请求 id（可选）
 */
public record SttResult(String text, String language, Long durationMs, String providerRequestId) {
}
