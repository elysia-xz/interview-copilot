package com.interviewcopilot.job;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * JD 解析结果的服务端严格校验（TASK-071）。
 *
 * <p>不信任模型输出：根类型、字段类型、枚举、长度、数量全部复核；任何一项不过，整份结果作废。
 * 校验只做结构校验，不修改任何数据。
 */
public final class JobParsePayloadValidator {

    /** 单次解析最多接受的要求条数。 */
    public static final int MAX_REQUIREMENTS = 100;
    /** 与 JobService 对 requirement 字段的长度限制保持一致。 */
    public static final int MAX_SKILL = 200;
    public static final int MAX_LEVEL = 60;
    public static final int MAX_EVIDENCE_HINT = 500;
    public static final int MAX_DOMAIN = 120;
    /** 合理年限上限，防止模型输出离谱数值。 */
    public static final double MAX_YEARS = 100.0;

    /** 要求类别（与 V3 job_requirement.category 的 CHECK 一致）。 */
    public static final Set<String> CATEGORIES = Set.of("MUST", "NICE", "EXPERIENCE", "DOMAIN", "SOFT");

    /** 职级（与 JobService.SENIORITY 一致）。 */
    public static final Set<String> SENIORITY = Set.of("JUNIOR", "MID", "SENIOR", "LEAD");

    private JobParsePayloadValidator() {
    }

    /** 校验失败原因（面向用户，不含模型原文）。 */
    public static final class InvalidPayloadException extends RuntimeException {

        private final String reason;

        InvalidPayloadException(String reason) {
            super(reason);
            this.reason = reason;
        }

        public String reason() {
            return reason;
        }
    }

    /** 单条岗位要求。 */
    public record Requirement(String category, String skill, String level, String evidenceHint) {
    }

    /** 解析后的强类型 JD 结构。 */
    public record Payload(String seniority, Double yearsRequired, String domain, List<Requirement> requirements) {
    }

    /**
     * 校验并构造强类型结果。
     *
     * @param raw 已解析成 Map 的 JSON（根必须是对象）
     */
    public static Payload validate(Object raw) {
        if (!(raw instanceof Map<?, ?> root)) {
            throw new InvalidPayloadException("模型返回的不是 JSON 对象");
        }

        String seniority = text(root, "seniority", 20);
        if (seniority != null && !SENIORITY.contains(seniority)) {
            throw new InvalidPayloadException("职级非法：" + seniority);
        }
        Double yearsRequired = years(root);
        String domain = text(root, "domain", MAX_DOMAIN);

        List<Requirement> requirements = new ArrayList<>();
        Set<String> seen = new LinkedHashSet<>();
        for (Object item : arrayOf(root, "requirements")) {
            Map<?, ?> node = asMap(item, "requirements");
            String category = text(node, "category", 20);
            if (category == null || !CATEGORIES.contains(category)) {
                throw new InvalidPayloadException("要求类别非法：" + category);
            }
            String skill = text(node, "skill", MAX_SKILL);
            if (skill == null || skill.isBlank()) {
                throw new InvalidPayloadException("要求缺少 skill");
            }
            String level = text(node, "level", MAX_LEVEL);
            String evidenceHint = text(node, "evidenceHint", MAX_EVIDENCE_HINT);

            // 同一条要求只保留一次（模型常重复输出）
            if (!seen.add(category + "\u0000" + skill.toLowerCase(Locale.ROOT))) {
                continue;
            }
            requirements.add(new Requirement(category, skill, level, evidenceHint));
            if (requirements.size() > MAX_REQUIREMENTS) {
                throw new InvalidPayloadException("要求条数超出上限（" + MAX_REQUIREMENTS + "）");
            }
        }
        return new Payload(seniority, yearsRequired, domain, requirements);
    }

    // ---- 字段级校验 ----

    private static List<Object> arrayOf(Map<?, ?> root, String key) {
        Object value = root.get(key);
        if (value == null) {
            return List.of();
        }
        if (!(value instanceof List<?> list)) {
            throw new InvalidPayloadException(key + " 必须是数组");
        }
        return new ArrayList<>(list);
    }

    private static Map<?, ?> asMap(Object item, String scope) {
        if (!(item instanceof Map<?, ?> map)) {
            throw new InvalidPayloadException(scope + " 的元素必须是对象");
        }
        return map;
    }

    /** 取字符串字段：允许 null；非字符串或超长一律拒绝，空白归一为 null。 */
    private static String text(Map<?, ?> node, String key, int maxLength) {
        Object value = node.get(key);
        if (value == null) {
            return null;
        }
        if (!(value instanceof String str)) {
            throw new InvalidPayloadException(key + " 必须是字符串或 null");
        }
        String trimmed = str.trim();
        if (trimmed.length() > maxLength) {
            throw new InvalidPayloadException(key + " 超出长度上限（" + maxLength + "）");
        }
        return trimmed.isEmpty() ? null : trimmed;
    }

    /** 年限：允许 null 或数字；非数字、负数、过大值一律拒绝。 */
    private static Double years(Map<?, ?> root) {
        Object value = root.get("yearsRequired");
        if (value == null) {
            return null;
        }
        if (!(value instanceof Number number)) {
            throw new InvalidPayloadException("yearsRequired 必须是数字或 null");
        }
        double years = number.doubleValue();
        if (!Double.isFinite(years) || years < 0 || years > MAX_YEARS) {
            throw new InvalidPayloadException("yearsRequired 超出合理范围（0-" + (int) MAX_YEARS + "）");
        }
        return years;
    }
}
