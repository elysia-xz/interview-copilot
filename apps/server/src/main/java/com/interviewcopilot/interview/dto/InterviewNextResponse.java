package com.interviewcopilot.interview.dto;

/**
 * 下一题/追问响应（TASK-082）。
 *
 * @param kind          QUESTION（新主问题）/ FOLLOW_UP（追问）/ CORRECTION（纠偏）/ FINISHED
 * @param question      面试官要提问的文本（FINISHED 时为 null）
 * @param turnNo        当前主问题编号（1 起）
 * @param followUpNo    本次是第几次追问（0 表示主问题）
 * @param followUpLimit 同一主问题最多追问次数（3）
 * @param finished      计划是否已全部问完
 * @param topic         当前主问题（FINISHED 时为 null）
 * @param plan          完整计划视图（供“计划预览/恢复”）
 * @param analysis      触发本次追问/纠偏的回答分析（新主问题/结束时为 null）
 * @param notice        计划来源/降级说明
 */
public record InterviewNextResponse(
        String kind,
        String question,
        int turnNo,
        int followUpNo,
        int followUpLimit,
        boolean finished,
        InterviewPlanItemView topic,
        InterviewPlanView plan,
        AnswerAnalysis analysis,
        String notice) {
}
