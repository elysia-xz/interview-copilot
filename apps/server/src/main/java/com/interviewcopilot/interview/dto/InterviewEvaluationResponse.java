package com.interviewcopilot.interview.dto;

import java.util.List;

/**
 * 双角色评价结果（TASK-088 / ADR-024）。
 *
 * @param interviewId           面试会话 id
 * @param userRole              用户角色快照（CANDIDATE / INTERVIEWER）
 * @param evaluatedMessageRole  被评价回答在 chat_message 中的 role（CANDIDATE→user；INTERVIEWER→assistant）
 * @param evaluatedSpeaker      被评价者的界面标签（由 user_role 反推）
 * @param turnNo                第几个“候选人式回答”（1 起）
 * @param dimensions            五个维度各自的结果（每个分数必须带 quote）
 * @param refused               是否无任何维度有依据（拒评：不给任何分数）
 * @param notice                说明（拒评或评价范围）
 */
public record InterviewEvaluationResponse(
        long interviewId,
        String userRole,
        String evaluatedMessageRole,
        String evaluatedSpeaker,
        int turnNo,
        List<EvaluationDimensionResult> dimensions,
        boolean refused,
        String notice) {
}
