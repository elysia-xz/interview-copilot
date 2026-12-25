package com.interviewcopilot.interview.dto;

/**
 * 回答提交后的判定（TASK-082）。
 *
 * @param turnNo            回答的是第几道主问题
 * @param followUpNo        回答的是该主问题的第几次追问（0 表示主问题）
 * @param analysis          四维判定结果
 * @param followUpExpected  下一次调用 /next 是否会产生追问/纠偏（受 ≤3 上限约束）
 * @param followUpLimit     同一主问题最多追问次数
 * @param notice            计划来源/降级说明
 */
public record InterviewAnswerResponse(
        int turnNo,
        int followUpNo,
        AnswerAnalysis analysis,
        boolean followUpExpected,
        int followUpLimit,
        String notice) {
}
