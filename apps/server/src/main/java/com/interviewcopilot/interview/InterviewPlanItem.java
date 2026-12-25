package com.interviewcopilot.interview;

import java.util.List;

/**
 * 面试计划中的一道主问题（TASK-082）。
 *
 * @param turnNo        主问题编号（1 起）
 * @param requirementId 对应岗位要求（按简历事实生成/通用问题时为 null）
 * @param category      岗位要求类别或事实类别/GENERAL
 * @param skill         主题技能（用于提问与追问措辞）
 * @param status        匹配状态 / FACT / GENERAL / null（仅岗位要求时未匹配）
 * @param priorityLevel HIGH / MEDIUM / LOW
 * @param theme         主题文案
 * @param factIds       相关证据事实 id（可能为空）
 * @param question      主问题文本（确定性生成）
 */
public record InterviewPlanItem(
        int turnNo,
        Long requirementId,
        String category,
        String skill,
        String status,
        String priorityLevel,
        String theme,
        List<Long> factIds,
        String question) {
}
