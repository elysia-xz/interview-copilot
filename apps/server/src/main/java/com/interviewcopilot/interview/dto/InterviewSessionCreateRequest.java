package com.interviewcopilot.interview.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;

/**
 * 创建面试会话请求（TASK-081）。
 *
 * <p>所有字段均可省略：`mode` 默认 `MOCK_INTERVIEW`、`userRole` 默认 `CANDIDATE`、
 * `aiPersona` 仅允许 `SELF`、`transcriptRetention` 默认 `DISCARD`、`voiceEnabled` 默认 `false`。
 */
public record InterviewSessionCreateRequest(
        @Size(max = 100, message = "title 长度不能超过 100")
        String title,

        String mode,
        String userRole,
        String aiPersona,
        String transcriptRetention,
        Boolean voiceEnabled,

        @Min(value = 1, message = "sttProviderId 须为正整数")
        Long sttProviderId,

        @Min(value = 1, message = "resumeId 须为正整数")
        Long resumeId,

        @Min(value = 1, message = "jobId 须为正整数")
        Long jobId,

        @Size(max = 20, message = "answerMode 过长")
        String answerMode,

        String difficulty,

        @Min(value = 1, message = "plannedTurns 至少为 1")
        @Max(value = 100, message = "plannedTurns 不能超过 100")
        Integer plannedTurns) {
}
