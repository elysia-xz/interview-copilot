package com.interviewcopilot.interview.dto;

import java.util.List;

/**
 * 单场训练报告（TASK-089）。
 *
 * <p>确定性生成（不调用模型）：仅基于本场已保存的 `interview_evaluation` 与回答原话；
 * 盲区来自实际低分/拒绝评分维度；**不输出总分、百分比或虚构趋势**。
 */
public record TrainingReportResponse(
        long interviewId,
        String title,
        String userRole,
        String status,
        int evaluatedTurns,
        boolean empty,
        String notice,
        List<TurnEvaluation> evaluations,
        List<BlindSpot> blindSpots,
        List<Gap> gaps,
        List<Suggestion> suggestions,
        List<NextRoundTopic> nextRound) {

    public record TurnEvaluation(int turnNo, List<EvaluationDimensionResult> dimensions) {
    }

    /** 盲区：来自实际低分维度（score ≤ 2），带原话证据。 */
    public record BlindSpot(String topic, String dimension, Integer score, String evidence, String reason) {
    }

    /** 缺口：维度无依据/拒评，或岗位要求未被回答覆盖。 */
    public record Gap(String topic, String reason) {
    }

    /** 可执行建议：具体主题 + 顺序 + 动作。 */
    public record Suggestion(int order, String topic, String action, String reason) {
    }

    /** 下一轮练习主题（按顺序）。 */
    public record NextRoundTopic(int order, String topic, String reason) {
    }
}
