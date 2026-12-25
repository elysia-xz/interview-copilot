package com.interviewcopilot.interview.dto;

/**
 * 面试会话响应（TASK-081）。
 *
 * <p>包含 `chat_session` 绑定（`sessionId`/`scene`）与 `user_role` 反推的 `roleLabels`；
 * 留存与语音开关为可空列的落库结果（`voiceEnabled` 默认 false）。
 */
public record InterviewSessionResponse(
        long id,
        long sessionId,
        String title,
        String scene,
        String promptCode,
        String mode,
        String userRole,
        String aiPersona,
        RoleLabels roleLabels,
        String transcriptRetention,
        boolean voiceEnabled,
        Long sttProviderId,
        Long resumeId,
        Long jobId,
        String answerMode,
        String difficulty,
        Integer plannedTurns,
        String status,
        String startedAt,
        String endedAt) {
}
