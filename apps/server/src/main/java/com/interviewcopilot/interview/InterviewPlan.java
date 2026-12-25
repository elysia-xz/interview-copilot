package com.interviewcopilot.interview;

import java.util.List;

/**
 * 面试计划（TASK-082）。确定性生成，不持久化、不调用模型；
 * 每次根据会话绑定的简历/岗位重新生成（同一数据得到同一计划）。
 *
 * @param items  主问题列表（按优先级排序）
 * @param notice 计划来源/降级说明（可为 null）
 */
public record InterviewPlan(List<InterviewPlanItem> items, String notice) {
}
