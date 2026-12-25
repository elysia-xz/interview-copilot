package com.interviewcopilot.interview.dto;

/**
 * 结束面试响应（TASK-081）。
 *
 * @param transcriptDeleted 是否按 DISCARD 策略物理删除了会话与消息
 */
public record InterviewFinishResponse(
        long id,
        long sessionId,
        String status,
        String transcriptRetention,
        boolean transcriptDeleted,
        String endedAt) {
}
