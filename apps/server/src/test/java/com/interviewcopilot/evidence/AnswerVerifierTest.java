package com.interviewcopilot.evidence;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

import com.interviewcopilot.evidence.AnswerVerifier;

/**
 * UT-EVID-005：事实核查器 C1–C5（TASK-078）。
 *
 * <p>覆盖 ADR-022 的 10 个必测场景中的核查侧：
 * 编造被剥离、数字必须有据、引用合法但语义不真实、已失效/他简历/AI 推断不可用、
 * 只有通用知识时归为 GENERAL_KNOWLEDGE。
 */
class AnswerVerifierTest {

    private final AnswerVerifier verifier = new AnswerVerifier(new AnswerStateMachine());

    private static AnswerClaim project(String text, Long factId) {
        return new AnswerClaim(text, factId, ClaimKind.PROJECT);
    }

    private static AnswerClaim general(String text) {
        return new AnswerClaim(text, null, ClaimKind.GENERAL);
    }

    private static AnswerPayload payload(String markdown, AnswerClaim... claims) {
        return new AnswerPayload(markdown, List.of(), List.of(claims), List.of(), List.of());
    }

    private static AnswerFactRow fact(
            long id, long resumeId, String category, String content, String techTerms,
            String sourceType, String confirmStatus) {
        return new AnswerFactRow(id, resumeId, category, content, techTerms, sourceType, confirmStatus);
    }

    private static AnswerFactRow confirmedFact(long id, String content, String category) {
        return fact(id, 1L, category, content, "", "USER_CONFIRMED", "CONFIRMED");
    }

    @Test
    void supportedClaimWithPerformanceEvidenceProducesSupported() {
        AnswerFactRow fact = confirmedFact(11,
                "负责 Redis 缓存重构，命中率从 70% 提升到 92%", "RESPONSIBILITY");
        String claimText = "我负责 Redis 缓存重构，命中率从 70% 提升到 92%";
        AnswerPayload payload = new AnswerPayload(claimText, List.of(11L),
                List.of(project(claimText, 11L)), List.of(), List.of());

        AnswerVerification result = verifier.verify(payload, 1L, Map.of(11L, fact));

        assertThat(result.status())
                .as("reason=%s; support=%s", result.claims().get(0).reason(), result.claims().get(0).support())
                .isEqualTo(AnswerStatus.SUPPORTED);
        assertThat(result.usedFactIds()).containsExactly(11L);
        assertThat(result.answerMarkdown()).contains(claimText);
        assertThat(result.gaps()).doesNotContain("缺量化指标：资料中没有对应的性能数据");
        assertThat(result.claims()).singleElement().satisfies(check -> {
            assertThat(check.support()).isEqualTo(ClaimSupport.SUPPORTED);
            assertThat(check.stripped()).isFalse();
        });
    }

    @Test
    void supportedWithoutMetricAddsQuantificationGap() {
        AnswerFactRow fact = confirmedFact(11, "负责使用 Redis 做缓存", "RESPONSIBILITY");
        String claimText = "我负责使用 Redis 做缓存";

        AnswerVerification result = verifier.verify(
                payload(claimText, project(claimText, 11L)), 1L, Map.of(11L, fact));

        // 场景 3：用户确认用 Redis，无性能数据 → SUPPORTED 但 gaps 含“缺量化指标”
        assertThat(result.status()).isEqualTo(AnswerStatus.SUPPORTED);
        assertThat(result.gaps()).anyMatch(gap -> gap.contains("缺量化指标"));
        assertThat(result.claims().get(0).support()).isEqualTo(ClaimSupport.SUPPORTED);
    }

    @Test
    void missingFactIdOrUnknownFactStripsClaimAndBecomesUnsupported() {
        String noFactId = "我负责支付系统缓存重构";
        String unknown = "我主导了风控系统";
        AnswerPayload payload = new AnswerPayload(
                noFactId + "。" + unknown + "。其他内容。",
                List.of(),
                List.of(project(noFactId, null), project(unknown, 999L)),
                List.of(), List.of());

        AnswerVerification result = verifier.verify(payload, 1L, Map.of());

        assertThat(result.status()).isEqualTo(AnswerStatus.UNSUPPORTED);
        assertThat(result.answerMarkdown()).doesNotContain(noFactId).doesNotContain(unknown);
        assertThat(result.answerMarkdown()).contains("其他内容");
        assertThat(result.claims()).allSatisfy(check -> {
            assertThat(check.support()).isEqualTo(ClaimSupport.UNSUPPORTED);
            assertThat(check.stripped()).isTrue();
            assertThat(check.reason()).contains("C1");
        });
        assertThat(result.usedFactIds()).isEmpty();
    }

    @Test
    void otherResumeRejectedDeletedAndAiInferredFactsAreStripped() {
        AnswerFactRow otherResume = fact(21, 2L, "RESPONSIBILITY",
                "负责 Redis 缓存重构", "", "USER_CONFIRMED", "CONFIRMED");
        AnswerFactRow rejected = fact(22, 1L, "RESPONSIBILITY",
                "负责 Redis 缓存重构", "", "RESUME_EXTRACTED", "REJECTED");
        AnswerFactRow deleted = fact(23, 1L, "RESPONSIBILITY",
                "负责 Redis 缓存重构", "", "USER_CONFIRMED", "DELETED");
        AnswerFactRow inferred = fact(24, 1L, "RESPONSIBILITY",
                "负责 Redis 缓存重构", "", "AI_INFERRED", "CONFIRMED");
        String text = "我负责 Redis 缓存重构";
        AnswerPayload payload = new AnswerPayload(
                text + "。",
                List.of(),
                List.of(project(text, 21L), project(text, 22L),
                        project(text, 23L), project(text, 24L)),
                List.of(), List.of());

        AnswerVerification result = verifier.verify(
                payload, 1L, Map.of(21L, otherResume, 22L, rejected, 23L, deleted, 24L, inferred));

        assertThat(result.status()).isEqualTo(AnswerStatus.UNSUPPORTED);
        assertThat(result.answerMarkdown()).doesNotContain("我负责 Redis 缓存重构");
        assertThat(result.claims()).allSatisfy(check -> {
            assertThat(check.support()).isEqualTo(ClaimSupport.UNSUPPORTED);
            assertThat(check.stripped()).isTrue();
            assertThat(check.reason()).contains("C2");
        });
        assertThat(result.usedFactIds()).isEmpty();
    }

    @Test
    void fabricatedCoreEntityOrUnverifiableStatementIsUnsupported() {
        AnswerFactRow fact = confirmedFact(11, "使用 Redis 做缓存", "TECH_USAGE");
        String fakeTech = "我使用 Kafka 做消息队列开发";
        String vague = "我做过这个";
        AnswerPayload payload = new AnswerPayload(
                fakeTech + "。" + vague + "。",
                List.of(),
                List.of(project(fakeTech, 11L), project(vague, 11L)),
                List.of(), List.of());

        AnswerVerification result = verifier.verify(payload, 1L, Map.of(11L, fact));

        assertThat(result.status()).isEqualTo(AnswerStatus.UNSUPPORTED);
        assertThat(result.answerMarkdown()).doesNotContain(fakeTech).doesNotContain(vague);
        assertThat(result.claims()).allSatisfy(check -> {
            assertThat(check.support()).isEqualTo(ClaimSupport.UNSUPPORTED);
            assertThat(check.stripped()).isTrue();
            assertThat(check.reason()).contains("C3");
        });
    }

    @Test
    void actionStrengthMismatchDowngradesWithoutStripping() {
        AnswerFactRow fact = confirmedFact(11, "参与 Redis 缓存重构", "RESPONSIBILITY");
        String claimText = "我主导 Redis 缓存重构";

        AnswerVerification result = verifier.verify(
                payload(claimText, project(claimText, 11L)), 1L, Map.of(11L, fact));

        assertThat(result.status()).isEqualTo(AnswerStatus.PARTIALLY_SUPPORTED);
        assertThat(result.claims().get(0).support()).isEqualTo(ClaimSupport.PARTIAL);
        assertThat(result.claims().get(0).stripped()).isFalse();
        assertThat(result.claims().get(0).reason()).contains("C3");
        assertThat(result.answerMarkdown()).contains(claimText);
    }

    @Test
    void fabricatedNumberIsMarkedNotDataAndBecomesPartial() {
        AnswerFactRow fact = confirmedFact(11, "负责 Redis 缓存", "RESPONSIBILITY");
        String claimText = "我负责 Redis 缓存，命中率提升 30%";

        AnswerVerification result = verifier.verify(
                payload(claimText, project(claimText, 11L)), 1L, Map.of(11L, fact));

        assertThat(result.status()).isEqualTo(AnswerStatus.PARTIALLY_SUPPORTED);
        assertThat(result.claims().get(0).support()).isEqualTo(ClaimSupport.PARTIAL);
        assertThat(result.claims().get(0).reason()).contains("C4");
        assertThat(result.claims().get(0).stripped()).isFalse();
        assertThat(result.answerMarkdown()).contains(claimText);
        assertThat(result.gaps()).anyMatch(gap -> gap.contains("资料中无此数据") && gap.contains("30"));
    }

    @Test
    void unconfirmedEvidenceCannotSupportSensitiveClaim() {
        AnswerFactRow fact = fact(11, 1L, "RESPONSIBILITY",
                "负责 Redis 缓存重构", "", "RESUME_EXTRACTED", "PENDING");
        String claimText = "我负责 Redis 缓存重构";

        AnswerVerification result = verifier.verify(
                payload(claimText, project(claimText, 11L)), 1L, Map.of(11L, fact));

        assertThat(result.status()).isEqualTo(AnswerStatus.PARTIALLY_SUPPORTED);
        assertThat(result.claims().get(0).support()).isEqualTo(ClaimSupport.PARTIAL);
        assertThat(result.claims().get(0).reason()).contains("C5");
        assertThat(result.answerMarkdown()).contains(claimText);
        assertThat(result.usedFactIds()).containsExactly(11L);
    }

    @Test
    void generalOnlyAnswerIsGeneralKnowledge() {
        String claimText = "Redis 是一个内存数据库";
        AnswerPayload payload = new AnswerPayload(
                claimText + "。", List.of(), List.of(general(claimText)), List.of(), List.of());

        AnswerVerification result = verifier.verify(payload, 1L, Map.of());

        assertThat(result.status()).isEqualTo(AnswerStatus.GENERAL_KNOWLEDGE);
        assertThat(result.claims().get(0).support()).isEqualTo(ClaimSupport.GENERAL);
        assertThat(result.claims().get(0).factId()).isNull();
        assertThat(result.usedFactIds()).isEmpty();
        assertThat(result.answerMarkdown()).contains(claimText);
    }

    @Test
    void mixedClaimsOverallStatusIsUnsupportedAndStripsOnlyFabricated() {
        AnswerFactRow fact = confirmedFact(11, "负责 Redis 缓存重构", "RESPONSIBILITY");
        String supported = "我负责 Redis 缓存重构";
        String fabricated = "我主导了支付系统重构";
        String general = "缓存击穿可通过互斥重建解决";
        AnswerPayload payload = new AnswerPayload(
                supported + "。" + fabricated + "。" + general + "。",
                List.of(11L),
                List.of(project(supported, 11L), project(fabricated, 999L), general(general)),
                List.of("补充一个缺口"), List.of("如果缓存雪崩怎么办？"));

        AnswerVerification result = verifier.verify(payload, 1L, Map.of(11L, fact));

        assertThat(result.status()).isEqualTo(AnswerStatus.UNSUPPORTED);
        assertThat(result.answerMarkdown()).contains(supported).contains(general);
        assertThat(result.answerMarkdown()).doesNotContain(fabricated);
        assertThat(result.usedFactIds()).containsExactly(11L);
        assertThat(result.gaps()).contains("补充一个缺口");
        assertThat(result.followUps()).containsExactly("如果缓存雪崩怎么办？");
        assertThat(result.claims()).extracting(AnswerClaimCheck::support)
                .containsExactly(ClaimSupport.SUPPORTED, ClaimSupport.UNSUPPORTED, ClaimSupport.GENERAL);
    }

    @Test
    void vagueLanguageCannotBeSupported() {
        AnswerFactRow fact = confirmedFact(11, "负责 Redis 缓存重构", "RESPONSIBILITY");
        String claimText = "我大幅提升了 Redis 缓存性能";

        AnswerVerification result = verifier.verify(
                payload(claimText, project(claimText, 11L)), 1L, Map.of(11L, fact));

        assertThat(result.status()).isEqualTo(AnswerStatus.PARTIALLY_SUPPORTED);
        assertThat(result.claims().get(0).support()).isEqualTo(ClaimSupport.PARTIAL);
        assertThat(result.claims().get(0).reason()).contains("泛化");
    }

    @Test
    void multipleProjectClaimsReferenceTheirOwnCorrectFactIds() {
        AnswerFactRow redis = confirmedFact(11, "负责支付系统缓存重构，使用 Redis", "RESPONSIBILITY");
        AnswerFactRow kafka = confirmedFact(12, "负责订单系统 Kafka 消息队列改造", "RESPONSIBILITY");
        String redisClaim = "我负责支付系统缓存重构，使用 Redis";
        String kafkaClaim = "我负责订单系统 Kafka 消息队列改造";
        AnswerPayload payload = new AnswerPayload(
                redisClaim + "。" + kafkaClaim + "。",
                List.of(12L, 11L),
                List.of(project(redisClaim, 11L), project(kafkaClaim, 12L)),
                List.of(), List.of());

        AnswerVerification result = verifier.verify(
                payload, 1L, Map.of(11L, redis, 12L, kafka));

        assertThat(result.status()).isEqualTo(AnswerStatus.SUPPORTED);
        assertThat(result.usedFactIds()).containsExactly(11L, 12L);
        assertThat(result.claims()).extracting(AnswerClaimCheck::factId)
                .containsExactly(11L, 12L);
        assertThat(result.answerMarkdown()).contains(redisClaim).contains(kafkaClaim);
    }

    @Test
    void modifiedOrDeletedFactMakesOldReferenceUnsupportedAndUsesNewFact() {
        AnswerFactRow deletedOld = fact(11, 1L, "RESPONSIBILITY",
                "负责 Redis 缓存重构", "", "USER_CONFIRMED", "DELETED");
        AnswerFactRow newFact = confirmedFact(12, "负责 Kafka 消息队列改造", "RESPONSIBILITY");
        String oldClaim = "我负责 Redis 缓存重构";
        String newClaim = "我负责 Kafka 消息队列改造";
        AnswerPayload payload = new AnswerPayload(
                oldClaim + "。" + newClaim + "。",
                List.of(),
                List.of(project(oldClaim, 11L), project(newClaim, 12L)),
                List.of(), List.of());

        AnswerVerification result = verifier.verify(
                payload, 1L, Map.of(11L, deletedOld, 12L, newFact));

        assertThat(result.status()).isEqualTo(AnswerStatus.UNSUPPORTED);
        assertThat(result.usedFactIds()).containsExactly(12L);
        assertThat(result.answerMarkdown()).doesNotContain(oldClaim).contains(newClaim);
        assertThat(result.claims().get(0).support()).isEqualTo(ClaimSupport.UNSUPPORTED);
        assertThat(result.claims().get(1).support()).isEqualTo(ClaimSupport.SUPPORTED);
    }

    @Test
    void principleModeStripsAllPersonalExperienceClaimsAndKeepsGeneralKnowledge() {
        AnswerFactRow fact = confirmedFact(11, "负责 Redis 缓存重构", "RESPONSIBILITY");
        String project = "我负责 Redis 缓存重构";
        String general = "缓存击穿可通过互斥重建解决";
        AnswerPayload payload = new AnswerPayload(
                project + "。" + general + "。",
                List.of(11L),
                List.of(project(project, 11L), general(general)),
                List.of(), List.of());

        AnswerVerification result = verifier.verify(
                payload, 1L, Map.of(11L, fact), AnswerMode.PRINCIPLE);

        assertThat(result.status()).isEqualTo(AnswerStatus.UNSUPPORTED);
        assertThat(result.answerMarkdown()).doesNotContain(project).contains(general);
        assertThat(result.usedFactIds()).isEmpty();
        assertThat(result.claims().get(0).support()).isEqualTo(ClaimSupport.UNSUPPORTED);
        assertThat(result.claims().get(0).reason()).contains("PRINCIPLE");
        assertThat(result.claims().get(0).stripped()).isTrue();
        assertThat(result.claims().get(1).support()).isEqualTo(ClaimSupport.GENERAL);
    }

    @Test
    void principleModeWithOnlyGeneralKnowledgeIsGeneralKnowledge() {
        String general = "Redis 是内存数据库";
        AnswerPayload payload = new AnswerPayload(
                general, List.of(), List.of(general(general)), List.of(), List.of());

        AnswerVerification result = verifier.verify(
                payload, 1L, Map.of(), AnswerMode.PRINCIPLE);

        assertThat(result.status()).isEqualTo(AnswerStatus.GENERAL_KNOWLEDGE);
        assertThat(result.answerMarkdown()).contains(general);
    }

    @Test
    void generalClaimWithStrayFactIdIsTreatedAsGeneral() {
        AnswerFactRow fact = confirmedFact(11, "负责 Redis 缓存重构", "RESPONSIBILITY");
        AnswerClaim generalWithFact = new AnswerClaim("Redis 是内存数据库", 11L, ClaimKind.GENERAL);

        AnswerVerification result = verifier.verify(
                new AnswerPayload("Redis 是内存数据库", List.of(11L), List.of(generalWithFact),
                        List.of(), List.of()),
                1L, Map.of(11L, fact));

        assertThat(result.status()).isEqualTo(AnswerStatus.GENERAL_KNOWLEDGE);
        assertThat(result.usedFactIds()).isEmpty();
        assertThat(result.claims().get(0).support()).isEqualTo(ClaimSupport.GENERAL);
        assertThat(result.claims().get(0).factId()).isNull();
    }
}
