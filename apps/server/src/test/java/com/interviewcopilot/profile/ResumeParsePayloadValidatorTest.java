package com.interviewcopilot.profile;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

/**
 * UT-PROF-003：简历解析结果的严格校验（TASK-067）。
 *
 * <p>这是"防编造"在**服务端**的硬约束：模型输出再漂亮，只要 excerpt 不能在原文中定位、
 * 或出现原文没有的量化数据，整份结果作废。
 */
class ResumeParsePayloadValidatorTest {

    private static final String RESUME = """
            张三 / Java 后端工程师
            工作经历：2020.03-2023.06 某电商公司 后端开发
            项目：订单系统重构
            负责订单服务的接口开发，使用 Redis 做热点缓存。
            项目成果：接口平均响应时间从 120ms 降到 60ms。
            技能：Java、Spring Boot、MySQL
            """;

    private static Map<String, Object> fact(String category, String content, String excerpt) {
        Map<String, Object> row = new java.util.HashMap<>();
        row.put("category", category);
        row.put("content", content);
        row.put("excerpt", excerpt);
        return row;
    }

    /** Map.of 不允许 null 值，用 HashMap 构造"summary 缺失"的工作经历。 */
    private static Map<String, Object> work() {
        Map<String, Object> row = new java.util.HashMap<>();
        row.put("company", "某电商公司");
        row.put("position", "后端开发");
        row.put("period", "2020.03-2023.06");
        row.put("summary", null);
        row.put("excerpt", "2020.03-2023.06 某电商公司 后端开发");
        return row;
    }

    @Test
    void acceptsGroundedPayload() {
        Object raw = Map.of(
                "works", List.of(work()),
                "projects", List.of(Map.of(
                        "name", "订单系统重构", "techStack", List.of("Redis"),
                        "excerpt", "项目：订单系统重构")),
                "facts", List.of(
                        fact("RESPONSIBILITY", "负责订单服务的接口开发", "负责订单服务的接口开发"),
                        fact("TECH_USAGE", "使用 Redis 做热点缓存", "使用 Redis 做热点缓存")));

        var payload = ResumeParsePayloadValidator.validate(raw, RESUME);

        assertThat(payload.works()).hasSize(1);
        assertThat(payload.projects()).hasSize(1);
        assertThat(payload.facts()).hasSize(2);
        assertThat(payload.facts().get(0).category()).isEqualTo("RESPONSIBILITY");
    }

    @Test
    void rejectsExcerptNotPresentInResume() {
        // 模型改写了原文（"主导"→原文其实是"负责"）
        Object raw = Map.of("facts", List.of(
                fact("RESPONSIBILITY", "主导订单服务架构设计", "主导订单服务的架构设计与落地")));

        assertThatThrownBy(() -> ResumeParsePayloadValidator.validate(raw, RESUME))
                .isInstanceOf(ResumeParsePayloadValidator.InvalidPayloadException.class)
                .hasMessageContaining("excerpt");
    }

    @Test
    void rejectsFabricatedMetricsWhenExcerptHasNoNumber() {
        // 内容有 QPS，但引用的原文里没有任何数字 → 拒绝
        Object raw = Map.of("facts", List.of(
                fact("METRIC", "接口 QPS 提升到 5000", "负责订单服务的接口开发")));

        assertThatThrownBy(() -> ResumeParsePayloadValidator.validate(raw, RESUME))
                .isInstanceOf(ResumeParsePayloadValidator.InvalidPayloadException.class)
                .hasMessageContaining("量化");
    }

    @Test
    void acceptsMetricThatActuallyAppearsInExcerpt() {
        Object raw = Map.of("facts", List.of(
                fact("METRIC", "响应时间从 120ms 降到 60ms", "接口平均响应时间从 120ms 降到 60ms")));

        var payload = ResumeParsePayloadValidator.validate(raw, RESUME);
        assertThat(payload.facts()).hasSize(1);
    }

    @Test
    void rejectsIllegalCategoryAndMissingFields() {
        Object badCategory = Map.of("facts", List.of(fact("ACHIEVEMENT", "x", "负责订单服务的接口开发")));
        assertThatThrownBy(() -> ResumeParsePayloadValidator.validate(badCategory, RESUME))
                .hasMessageContaining("类别");

        Object missingExcerpt = Map.of("facts", List.of(Map.of("category", "OTHER", "content", "x")));
        assertThatThrownBy(() -> ResumeParsePayloadValidator.validate(missingExcerpt, RESUME))
                .hasMessageContaining("excerpt");
    }

    @Test
    void rejectsWrongTypesAndOversizeText() {
        Object wrongType = Map.of("facts", "not-an-array");
        assertThatThrownBy(() -> ResumeParsePayloadValidator.validate(wrongType, RESUME))
                .hasMessageContaining("数组");

        Object tooLong = Map.of("facts", List.of(
                fact("OTHER", "长".repeat(600), "负责订单服务的接口开发")));
        assertThatThrownBy(() -> ResumeParsePayloadValidator.validate(tooLong, RESUME))
                .hasMessageContaining("长度");
    }

    @Test
    void rejectsNonObjectRoot() {
        assertThatThrownBy(() -> ResumeParsePayloadValidator.validate(List.of("x"), RESUME))
                .hasMessageContaining("JSON 对象");
    }

    @Test
    void deduplicatesIdenticalFacts() {
        Object raw = Map.of("facts", List.of(
                fact("TECH_USAGE", "使用 Redis 做热点缓存", "使用 Redis 做热点缓存"),
                fact("TECH_USAGE", "使用 Redis 做热点缓存", "使用 Redis 做热点缓存")));

        assertThat(ResumeParsePayloadValidator.validate(raw, RESUME).facts()).hasSize(1);
    }

    @Test
    void toleratesWhitespaceDifferencesAcrossLines() {
        // 原文中该句跨行/多空格，excerpt 归一后仍应匹配
        Object raw = Map.of("facts", List.of(
                fact("RESPONSIBILITY", "负责订单服务的接口开发", "负责订单服务的  接口开发")));

        assertThat(ResumeParsePayloadValidator.validate(raw, RESUME).facts()).hasSize(1);
    }
}
