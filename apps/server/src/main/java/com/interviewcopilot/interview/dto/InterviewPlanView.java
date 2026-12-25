package com.interviewcopilot.interview.dto;

import java.util.List;

/**
 * 面试计划视图（TASK-082）。
 *
 * @param configuredTurns 会话配置的题数（plannedTurns 或默认 5）
 * @param totalTurns      实际生成的题数（可用主题不足时可能小于 configuredTurns）
 * @param items           计划条目（含是否已问过）
 * @param notice          计划来源/降级说明
 */
public record InterviewPlanView(
        int configuredTurns,
        int totalTurns,
        List<InterviewPlanItemView> items,
        String notice) {
}
