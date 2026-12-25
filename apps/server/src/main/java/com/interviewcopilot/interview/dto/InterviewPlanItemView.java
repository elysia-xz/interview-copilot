package com.interviewcopilot.interview.dto;

import java.util.List;

/** 计划条目视图（TASK-082；供端点的计划预览与当前题目使用）。 */
public record InterviewPlanItemView(
        int turnNo,
        Long requirementId,
        String category,
        String skill,
        String status,
        String priorityLevel,
        String theme,
        List<Long> factIds,
        String question,
        boolean asked) {
}
