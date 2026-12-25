package com.interviewcopilot.interview.dto;

/** 历史训练记录条目（TASK-090）。 */
public record TrainingHistoryItem(
        long interviewId,
        String title,
        String userRole,
        String status,
        String transcriptRetention,
        String startedAt,
        String endedAt,
        int evaluatedTurns,
        boolean hasReport) {
}
