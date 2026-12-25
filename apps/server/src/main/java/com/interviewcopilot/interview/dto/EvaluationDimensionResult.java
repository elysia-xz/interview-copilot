package com.interviewcopilot.interview.dto;

/**
 * 单个评价维度的结果（TASK-088）。
 *
 * <p>`score` 为 1–5 或 `null`；**每个有分数的维度都必须带 `quote`（逐字来自被评价的回答）**；
 * 找不到可引用依据时 `score=null` 且 `rationale` 说明拒评原因。无总分/百分比字段。
 */
public record EvaluationDimensionResult(
        String dimension,
        String label,
        Integer score,
        String rationale,
        String quote) {
}
