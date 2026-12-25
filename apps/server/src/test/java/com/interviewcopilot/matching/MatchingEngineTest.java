package com.interviewcopilot.matching;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.junit.jupiter.api.Test;

import com.interviewcopilot.matching.MatchingEngine.FactInput;
import com.interviewcopilot.matching.MatchingEngine.MatchItem;
import com.interviewcopilot.matching.MatchingEngine.RequirementInput;

/**
 * UT-MATCH-001：匹配引擎五状态与证据链（TASK-073）。
 *
 * <p>覆盖：五状态、空证据、REJECTED 只产生"用户已确认缺口"、DELETED/AI_INFERRED/
 * GENERAL_KNOWLEDGE 不参与、fact_ids 正确、无证据不出证据强度、文案禁用语。
 */
class MatchingEngineTest {

    private final MatchingEngine engine = new MatchingEngine();

    private static RequirementInput req(long id, String skill) {
        return new RequirementInput(id, "MUST", skill, null, null, "CONFIRMED");
    }

    private static FactInput fact(
            long id, String content, String status, String category, String techTerms, String sourceType) {
        return new FactInput(id, category, content, techTerms, status, sourceType);
    }

    private static FactInput confirmed(long id, String content, String category, String techTerms) {
        return fact(id, content, "CONFIRMED", category, techTerms, "USER_CONFIRMED");
    }

    private static FactInput pending(long id, String content, String category, String techTerms) {
        return fact(id, content, "PENDING", category, techTerms, "RESUME_EXTRACTED");
    }

    private static FactInput rejected(long id, String content, String category, String techTerms) {
        return fact(id, content, "REJECTED", category, techTerms, "RESUME_EXTRACTED");
    }

    private static MatchItem byRequirement(List<MatchItem> items, long requirementId) {
        return items.stream().filter(item -> item.requirementId() == requirementId).findFirst().orElseThrow();
    }

    @Test
    void coversAllFiveStatusesWithCorrectEvidence() {
        List<MatchItem> items = engine.evaluate(
                List.of(
                        req(1, "Redis"),
                        req(2, "Kafka"),
                        req(3, "Go"),
                        req(4, "Docker"),
                        req(5, "Python")),
                List.of(
                        confirmed(11, "负责支付系统缓存重构，使用 Redis 分布式锁解决重复支付问题",
                                "RESPONSIBILITY", "Redis"),
                        confirmed(12, "熟悉 Kafka", "TECH_USAGE", "Kafka"),
                        pending(13, "使用 Docker 部署过服务", "TECH_USAGE", "Docker"),
                        rejected(14, "熟悉 Python", "TECH_USAGE", "Python")));

        Map<Long, MatchItem> map = items.stream()
                .collect(Collectors.toMap(MatchItem::requirementId, Function.identity()));

        assertThat(map.get(1L).status()).isEqualTo("MATCHED");
        assertThat(map.get(1L).factIds()).containsExactly(11L);
        assertThat(map.get(1L).evidenceScore()).isEqualTo(1.0);

        assertThat(map.get(2L).status()).isEqualTo("PARTIALLY_MATCHED");
        assertThat(map.get(2L).factIds()).containsExactly(12L);
        assertThat(map.get(2L).evidenceScore()).isEqualTo(0.5);

        assertThat(map.get(3L).status()).isEqualTo("NOT_EVIDENCED");
        assertThat(map.get(3L).factIds()).isEmpty();
        assertThat(map.get(3L).evidenceScore()).isNull();

        assertThat(map.get(4L).status()).isEqualTo("NEEDS_CONFIRMATION");
        assertThat(map.get(4L).factIds()).containsExactly(13L);
        assertThat(map.get(4L).evidenceScore()).isNull();

        // 已拒绝的事实不作为证据；仅表示用户确认了缺口
        assertThat(map.get(5L).status()).isEqualTo("USER_CONFIRMED_GAP");
        assertThat(map.get(5L).factIds()).isEmpty();
        assertThat(map.get(5L).evidenceScore()).isNull();

        assertThat(items).hasSize(5);
    }

    @Test
    void deletedFactsDoNotParticipate() {
        List<MatchItem> items = engine.evaluate(
                List.of(req(1, "Go")),
                List.of(fact(11, "使用 Go 开发服务", "DELETED", "RESPONSIBILITY", "Go", "USER_CONFIRMED")));

        assertThat(items).hasSize(1);
        assertThat(items.get(0).status()).isEqualTo("NOT_EVIDENCED");
        assertThat(items.get(0).factIds()).isEmpty();
    }

    @Test
    void aiInferredAndGeneralKnowledgeNeverBecomeEvidence() {
        List<MatchItem> items = engine.evaluate(
                List.of(req(1, "Rust"), req(2, "Kubernetes")),
                List.of(
                        fact(11, "使用 Rust 开发服务", "CONFIRMED", "TECH_USAGE", "Rust", "AI_INFERRED"),
                        fact(12, "使用 Kubernetes 部署服务", "CONFIRMED", "TECH_USAGE", "Kubernetes",
                                "GENERAL_KNOWLEDGE")));

        assertThat(items).allSatisfy(item -> {
            assertThat(item.status()).isEqualTo("NOT_EVIDENCED");
            assertThat(item.factIds()).isEmpty();
            assertThat(item.evidenceScore()).isNull();
        });
    }

    @Test
    void rejectedFactDoesNotOverrideActiveEvidence() {
        List<MatchItem> items = engine.evaluate(
                List.of(req(1, "Redis"), req(2, "Docker")),
                List.of(
                        confirmed(11, "熟悉 Redis", "TECH_USAGE", "Redis"),
                        rejected(12, "熟悉 Redis", "TECH_USAGE", "Redis"),
                        pending(13, "使用 Docker 部署服务", "TECH_USAGE", "Docker"),
                        rejected(14, "熟悉 Docker", "TECH_USAGE", "Docker")));

        // 有已确认的浅层证据 → 部分匹配，不用待确认/已拒绝事实替代
        assertThat(byRequirement(items, 1).status()).isEqualTo("PARTIALLY_MATCHED");
        assertThat(byRequirement(items, 1).factIds()).containsExactly(11L);
        // 有代确认证据 → 需确认，已拒绝事实不进 fact_ids
        assertThat(byRequirement(items, 2).status()).isEqualTo("NEEDS_CONFIRMATION");
        assertThat(byRequirement(items, 2).factIds()).containsExactly(13L);
    }

    @Test
    void allMatchingConfirmedFactsAppearAsEvidence() {
        List<MatchItem> items = engine.evaluate(
                List.of(req(1, "Redis")),
                List.of(
                        confirmed(15, "负责缓存系统优化，使用 Redis 降低延迟", "RESPONSIBILITY", "Redis"),
                        confirmed(12, "熟悉 Redis", "TECH_USAGE", "Redis"),
                        confirmed(14, "完成 Redis 集群迁移方案", "SOLUTION", "Redis")));

        MatchItem item = items.get(0);
        assertThat(item.status()).isEqualTo("MATCHED");
        // fact_ids 去重、排序，包含所有已确认的匹配事实
        assertThat(item.factIds()).containsExactly(12L, 14L, 15L);
    }

    @Test
    void scenarioCategoryMakesConfirmedMentionSufficient() {
        List<MatchItem> items = engine.evaluate(
                List.of(req(1, "Redis")),
                List.of(confirmed(11, "Redis", "RESULT", "Redis")));

        assertThat(items.get(0).status()).isEqualTo("MATCHED");
    }

    @Test
    void synonymMatchesCachedSkill() {
        List<MatchItem> items = engine.evaluate(
                List.of(req(1, "Redis")),
                List.of(confirmed(11, "负责支付缓存改造，使用缓存降低数据库压力", "RESPONSIBILITY", "")));

        assertThat(items.get(0).status()).isEqualTo("MATCHED");
        assertThat(items.get(0).factIds()).containsExactly(11L);
    }

    @Test
    void asciiTokenBoundaryAvoidsJavaScriptFalsePositive() {
        List<MatchItem> items = engine.evaluate(
                List.of(req(1, "Java")),
                List.of(confirmed(11, "负责 JavaScript 前端开发", "RESPONSIBILITY", "JavaScript")));

        assertThat(items.get(0).status()).isEqualTo("NOT_EVIDENCED");
    }

    @Test
    void emptyInputsAreSafe() {
        assertThat(engine.evaluate(List.of(), List.of())).isEmpty();

        List<MatchItem> items = engine.evaluate(List.of(req(1, "Redis")), List.of());
        assertThat(items).hasSize(1);
        assertThat(items.get(0).status()).isEqualTo("NOT_EVIDENCED");
        assertThat(items.get(0).gapQuestion()).isNotBlank();
    }

    @Test
    void gapQuestionsNeverAssertIncapability() {
        List<MatchItem> items = engine.evaluate(
                List.of(req(1, "Redis"), req(2, "Kafka"), req(3, "Go"), req(4, "Docker"), req(5, "Python")),
                List.of(
                        confirmed(11, "负责支付系统缓存重构，使用 Redis 分布式锁", "RESPONSIBILITY", "Redis"),
                        confirmed(12, "熟悉 Kafka", "TECH_USAGE", "Kafka"),
                        pending(13, "使用 Docker 部署服务", "TECH_USAGE", "Docker"),
                        rejected(14, "熟悉 Python", "TECH_USAGE", "Python")));

        for (MatchItem item : items) {
            if (item.gapQuestion() != null) {
                assertThat(item.gapQuestion())
                        .doesNotContain("不具备")
                        .doesNotContain("不会")
                        .doesNotContain("没有相关");
            }
        }
    }

    @Test
    void noEvidenceMeansNoScore() {
        List<MatchItem> items = engine.evaluate(
                List.of(req(1, "Go"), req(2, "Docker"), req(3, "Python")),
                List.of(
                        pending(11, "使用 Docker 部署服务", "TECH_USAGE", "Docker"),
                        rejected(12, "熟悉 Python", "TECH_USAGE", "Python")));

        assertThat(items).allSatisfy(item -> assertThat(item.evidenceScore()).isNull());
    }
}
