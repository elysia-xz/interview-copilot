package com.interviewcopilot.interview;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.junit.jupiter.api.Test;

import com.interviewcopilot.evidence.AnswerFactRow;
import com.interviewcopilot.interview.dto.AnswerAnalysis;

/**
 * UT-INTV-002：回答四维判定与追问/纠偏话术（TASK-082）。
 *
 * <p>覆盖：清晰→推进、含糊→追问（≤3 变体）、与已确认事实矛盾→纠偏、无已确认事实时否认不算错误。
 */
class InterviewAnswerAnalyzerTest {

    private final InterviewAnswerAnalyzer analyzer = new InterviewAnswerAnalyzer();

    private static InterviewPlanItem topic(String skill, List<Long> factIds) {
        return new InterviewPlanItem(
                1, 21L, "MUST", skill, "MATCHED", "HIGH", skill, factIds,
                "请结合真实项目说明你在「" + skill + "」上的做法。");
    }

    private static AnswerFactRow fact(
            long id, String content, String techTerms, String sourceType, String confirmStatus) {
        return new AnswerFactRow(
                id, 1L, "RESPONSIBILITY", content, techTerms, sourceType, confirmStatus);
    }

    private static AnswerFactRow confirmedRedisFact() {
        return fact(11, "负责 Redis 缓存重构", "Redis,缓存", "USER_CONFIRMED", "CONFIRMED");
    }

    @Test
    void clearAnswerPassesAllDimensionsWithoutFollowUp() {
        AnswerAnalysis analysis = analyzer.analyze(
                topic("Redis", List.of(11L)),
                "我负责 Redis 缓存重构，使用分布式锁解决缓存击穿问题。",
                List.of(confirmedRedisFact()));

        assertThat(analysis.verdict()).isEqualTo(InterviewAnswerAnalyzer.VERDICT_CLEAR);
        assertThat(analysis.correctness()).isEqualTo(InterviewAnswerAnalyzer.CORRECTNESS_OK);
        assertThat(analysis.depth()).isEqualTo(InterviewAnswerAnalyzer.DEPTH_ADEQUATE);
        assertThat(analysis.authenticity()).isEqualTo(InterviewAnswerAnalyzer.AUTH_GROUNDED);
        assertThat(analysis.referencedFactIds()).isEmpty();
        assertThat(analysis.reason()).contains("具体做法");
    }

    @Test
    void vagueShortAnswerIsVagueWithDistinctFollowUpVariants() {
        AnswerAnalysis analysis = analyzer.analyze(
                topic("Redis", List.of(11L)), "还行吧，大概了解 Redis",
                List.of(confirmedRedisFact()));

        assertThat(analysis.verdict()).isEqualTo(InterviewAnswerAnalyzer.VERDICT_VAGUE);
        assertThat(analysis.correctness()).isEqualTo(InterviewAnswerAnalyzer.CORRECTNESS_OK);
        assertThat(analysis.depth()).isEqualTo(InterviewAnswerAnalyzer.DEPTH_SHALLOW);
        assertThat(analysis.reason()).contains("含糊").contains("简短");

        String first = analyzer.followUpText(topic("Redis", List.of(11L)), analysis, 1, null);
        String second = analyzer.followUpText(topic("Redis", List.of(11L)), analysis, 2, null);
        String third = analyzer.followUpText(topic("Redis", List.of(11L)), analysis, 3, null);

        assertThat(first).contains("Redis").contains("实际做法");
        assertThat(second).contains("其他方案").contains("代价");
        assertThat(third).contains("结果").contains("量化");
        assertThat(List.of(first, second, third)).doesNotHaveDuplicates();
    }

    @Test
    void denialOfConfirmedFactIsWrongAndCorrectionCitesFact() {
        AnswerAnalysis analysis = analyzer.analyze(
                topic("Redis", List.of(11L)),
                "我没有用过 Redis，也不太了解缓存",
                List.of(confirmedRedisFact()));

        assertThat(analysis.verdict()).isEqualTo(InterviewAnswerAnalyzer.VERDICT_WRONG);
        assertThat(analysis.correctness()).isEqualTo(InterviewAnswerAnalyzer.CORRECTNESS_CONTRADICTION);
        assertThat(analysis.authenticity()).isEqualTo(InterviewAnswerAnalyzer.AUTH_UNVERIFIED);
        assertThat(analysis.referencedFactIds()).containsExactly(11L);
        assertThat(analysis.reason()).contains("不一致").contains("#11");

        String correction = analyzer.followUpText(
                topic("Redis", List.of(11L)), analysis, 1, "负责 Redis 缓存重构");
        assertThat(correction).contains("先更正一下")
                .contains("已确认")
                .contains("负责 Redis 缓存重构")
                .contains("Redis");
    }

    @Test
    void denialWithoutConfirmedEvidenceIsNotWrong() {
        AnswerAnalysis analysis = analyzer.analyze(
                topic("Redis", List.of()), "我没有用过 Redis", List.of());

        assertThat(analysis.verdict()).isNotEqualTo(InterviewAnswerAnalyzer.VERDICT_WRONG);
        assertThat(analysis.correctness()).isNotEqualTo(InterviewAnswerAnalyzer.CORRECTNESS_CONTRADICTION);
        assertThat(analysis.referencedFactIds()).isEmpty();
        assertThat(analysis.authenticity()).isEqualTo(InterviewAnswerAnalyzer.AUTH_NOT_APPLICABLE);
    }

    @Test
    void pendingOrInferredFactDoesNotCreateContradiction() {
        AnswerFactRow pending = fact(11, "负责 Redis 缓存重构", "Redis,缓存",
                "RESUME_EXTRACTED", "PENDING");
        AnswerFactRow inferred = fact(12, "使用 Redis 做缓存", "Redis,缓存",
                "AI_INFERRED", "CONFIRMED");

        AnswerAnalysis analysis = analyzer.analyze(
                topic("Redis", List.of(11L, 12L)),
                "我没有用过 Redis", List.of(pending, inferred));

        assertThat(analysis.verdict()).isNotEqualTo(InterviewAnswerAnalyzer.VERDICT_WRONG);
        assertThat(analysis.referencedFactIds()).isEmpty();
    }

    @Test
    void tradeoffAndAuthenticityDimensionsAreReported() {
        AnswerAnalysis withTradeoff = analyzer.analyze(
                topic("Redis", List.of()),
                "我负责过缓存相关开发，但是当时主要做的是本地缓存，也在学习分布式缓存的方案与取舍",
                List.of());
        assertThat(withTradeoff.tradeoff()).isEqualTo(InterviewAnswerAnalyzer.TRADEOFF_PRESENT);
        assertThat(withTradeoff.authenticity()).isEqualTo(InterviewAnswerAnalyzer.AUTH_NOT_APPLICABLE);
        assertThat(withTradeoff.verdict()).isEqualTo(InterviewAnswerAnalyzer.VERDICT_CLEAR);

        AnswerAnalysis withFact = analyzer.analyze(
                topic("Redis", List.of(11L)),
                "我负责 Redis 缓存重构，并权衡过互斥重建与逻辑过期的方案",
                List.of(confirmedRedisFact()));
        assertThat(withFact.tradeoff()).isEqualTo(InterviewAnswerAnalyzer.TRADEOFF_PRESENT);
        assertThat(withFact.authenticity()).isEqualTo(InterviewAnswerAnalyzer.AUTH_GROUNDED);

        AnswerAnalysis withoutTradeoff = analyzer.analyze(
                topic("Redis", List.of(11L)),
                "我负责 Redis 缓存重构，使用分布式锁解决缓存击穿问题。",
                List.of(confirmedRedisFact()));
        assertThat(withoutTradeoff.tradeoff()).isEqualTo(InterviewAnswerAnalyzer.TRADEOFF_MISSING);
    }

    @Test
    void longButHollowAnswerIsStillVague() {
        AnswerAnalysis analysis = analyzer.analyze(
                topic("Redis", List.of()), "我觉得这个技术非常重要而且很有意思，我平时也会多学习多关注。",
                List.of());

        assertThat(analysis.verdict()).isEqualTo(InterviewAnswerAnalyzer.VERDICT_VAGUE);
        assertThat(analysis.depth()).isEqualTo(InterviewAnswerAnalyzer.DEPTH_SHALLOW);
    }
}
