package com.interviewcopilot.job;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

/**
 * UT-JOB-003：JD 解析结果的严格校验（TASK-071）。
 *
 * <p>模型输出必须先通过结构校验（类型/枚举/长度/数量），否则整份作废。
 */
class JobParsePayloadValidatorTest {

    private static Map<String, Object> requirement(
            String category, String skill, String level, String evidenceHint) {
        Map<String, Object> row = new HashMap<>();
        row.put("category", category);
        row.put("skill", skill);
        row.put("level", level);
        row.put("evidenceHint", evidenceHint);
        return row;
    }

    @Test
    void acceptsAllCategoriesAndMetadata() {
        Map<String, Object> root = new HashMap<>();
        root.put("seniority", "MID");
        root.put("yearsRequired", 3);
        root.put("domain", "电商");
        root.put("requirements", List.of(
                requirement("MUST", "Java", "精通", "精通 Java"),
                requirement("NICE", "Kafka", "熟悉", "熟悉 Kafka 优先"),
                requirement("EXPERIENCE", "3年以上后端开发经验", null, "3年以上后端开发经验"),
                requirement("DOMAIN", "电商业务", null, "电商业务"),
                requirement("SOFT", "沟通协作", null, "良好的沟通协作能力")));

        var payload = JobParsePayloadValidator.validate(root);

        assertThat(payload.seniority()).isEqualTo("MID");
        assertThat(payload.yearsRequired()).isEqualTo(3.0);
        assertThat(payload.domain()).isEqualTo("电商");
        assertThat(payload.requirements()).hasSize(5);
        assertThat(payload.requirements())
                .extracting(JobParsePayloadValidator.Requirement::category)
                .containsExactly("MUST", "NICE", "EXPERIENCE", "DOMAIN", "SOFT");
    }

    @Test
    void optionalFieldsCanBeMissingOrBlank() {
        Object raw = Map.of("requirements", List.of(
                Map.of("category", "MUST", "skill", "Java", "level", " ", "evidenceHint", " ")));

        var payload = JobParsePayloadValidator.validate(raw);

        assertThat(payload.seniority()).isNull();
        assertThat(payload.yearsRequired()).isNull();
        assertThat(payload.domain()).isNull();
        assertThat(payload.requirements()).hasSize(1);
        assertThat(payload.requirements().get(0).level()).isNull();
        assertThat(payload.requirements().get(0).evidenceHint()).isNull();
        assertThat(JobParsePayloadValidator.validate(Map.of()).requirements()).isEmpty();
    }

    @Test
    void deduplicatesSameCategoryAndSkill() {
        Object raw = Map.of("requirements", List.of(
                requirement("MUST", "Java", "精通", "精通 Java"),
                requirement("MUST", "java", "熟练", "熟悉 Java")));

        assertThat(JobParsePayloadValidator.validate(raw).requirements()).hasSize(1);
    }

    @Test
    void rejectsIllegalCategoryAndSeniority() {
        assertThatThrownBy(() -> JobParsePayloadValidator.validate(
                Map.of("requirements", List.of(requirement("MUST_HAVE", "Java", null, null)))))
                .isInstanceOf(JobParsePayloadValidator.InvalidPayloadException.class)
                .hasMessageContaining("类别");

        assertThatThrownBy(() -> JobParsePayloadValidator.validate(Map.of("seniority", "EXPERT")))
                .isInstanceOf(JobParsePayloadValidator.InvalidPayloadException.class)
                .hasMessageContaining("职级");
    }

    @Test
    void rejectsWrongTypesAndMissingSkill() {
        assertThatThrownBy(() -> JobParsePayloadValidator.validate(List.of("x")))
                .hasMessageContaining("JSON 对象");
        assertThatThrownBy(() -> JobParsePayloadValidator.validate(Map.of("requirements", "not-array")))
                .hasMessageContaining("数组");
        assertThatThrownBy(() -> JobParsePayloadValidator.validate(
                Map.of("requirements", List.of("not-object"))))
                .hasMessageContaining("对象");
        assertThatThrownBy(() -> JobParsePayloadValidator.validate(
                Map.of("requirements", List.of(requirement("MUST", " ", null, null)))))
                .hasMessageContaining("缺少 skill");
        assertThatThrownBy(() -> JobParsePayloadValidator.validate(
                Map.of("requirements", List.of(Map.of("category", 123, "skill", "Java")))))
                .hasMessageContaining("字符串");
    }

    @Test
    void rejectsOversizeText() {
        assertThatThrownBy(() -> JobParsePayloadValidator.validate(
                Map.of("requirements", List.of(
                        requirement("MUST", "x".repeat(201), null, null)))))
                .hasMessageContaining("长度上限");

        assertThatThrownBy(() -> JobParsePayloadValidator.validate(
                Map.of("requirements", List.of(
                        requirement("MUST", "Java", "x".repeat(61), null)))))
                .hasMessageContaining("长度上限");

        assertThatThrownBy(() -> JobParsePayloadValidator.validate(
                Map.of("requirements", List.of(
                        requirement("MUST", "Java", null, "x".repeat(501))))))
                .hasMessageContaining("长度上限");

        assertThatThrownBy(() -> JobParsePayloadValidator.validate(Map.of("domain", "x".repeat(121))))
                .hasMessageContaining("长度上限");
    }

    @Test
    void validatesYearsRangeAndType() {
        assertThat(JobParsePayloadValidator.validate(Map.of("yearsRequired", 100)).yearsRequired())
                .isEqualTo(100.0);

        assertThatThrownBy(() -> JobParsePayloadValidator.validate(Map.of("yearsRequired", "3")))
                .hasMessageContaining("yearsRequired");
        assertThatThrownBy(() -> JobParsePayloadValidator.validate(Map.of("yearsRequired", -1)))
                .hasMessageContaining("yearsRequired");
        assertThatThrownBy(() -> JobParsePayloadValidator.validate(Map.of("yearsRequired", 101)))
                .hasMessageContaining("yearsRequired");
    }

    @Test
    void rejectsTooManyRequirements() {
        List<Object> items = new ArrayList<>();
        for (int i = 0; i < 101; i++) {
            items.add(requirement("MUST", "技能" + i, null, null));
        }
        assertThatThrownBy(() -> JobParsePayloadValidator.validate(Map.of("requirements", items)))
                .hasMessageContaining("上限");
    }
}
