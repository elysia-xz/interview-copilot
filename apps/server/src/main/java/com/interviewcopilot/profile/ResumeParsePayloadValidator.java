package com.interviewcopilot.profile;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * 简历解析结果的服务端严格校验（TASK-067）。
 *
 * <p>**不信任模型输出**：类型、枚举、长度、数量、以及"excerpt 必须逐字出现在简历原文中"
 * 全部在服务端复核。任何一项不过 → 整份结果作废（不写半成品）。
 */
public final class ResumeParsePayloadValidator {

    /** 数量上限：防止一次解析写出成千上万条事实。 */
    public static final int MAX_WORKS = 20;
    public static final int MAX_PROJECTS = 30;
    public static final int MAX_FACTS = 120;
    /** 单字段文本上限。 */
    public static final int MAX_TEXT = 500;
    /** excerpt 最短长度：太短无法定位（如"负责"）。 */
    public static final int MIN_EXCERPT = 6;

    /** 事实类别（与 V3 `project_fact.category` 的 CHECK 约束一致）。 */
    public static final Set<String> CATEGORIES = Set.of(
            "RESPONSIBILITY", "TECH_USAGE", "DIFFICULTY", "SOLUTION", "RESULT", "METRIC", "OTHER");

    /** 数字提取：任何数字型陈述都必须能在原文片段中找到对应值（防编造指标）。 */
    private static final Pattern NUMBER = Pattern.compile("\\d+(?:\\.\\d+)?");

    private ResumeParsePayloadValidator() {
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

    // ---- 解析后的强类型模型 ----

    public record Work(String company, String position, String period, String summary, String excerpt) {
    }

    public record Project(String name, String role, String period, List<String> techStack,
                          String summary, String excerpt) {
    }

    public record Fact(String category, String content, String projectName, List<String> techTerms,
                       String excerpt) {
    }

    public record Payload(List<Work> works, List<Project> projects, List<Fact> facts) {
    }

    /**
     * 校验并构造强类型结果。
     *
     * @param raw       已解析成 map 的 JSON（根必须是对象）
     * @param resumeText 简历原文（用于 excerpt 定位）
     */
    @SuppressWarnings("unchecked")
    public static Payload validate(Object raw, String resumeText) {
        if (!(raw instanceof java.util.Map<?, ?> root)) {
            throw new InvalidPayloadException("模型返回的不是 JSON 对象");
        }
        String normalizedResume = normalizeForMatch(resumeText);

        List<Work> works = new ArrayList<>();
        for (Object item : arrayOf(root, "works")) {
            var node = asMap(item, "works");
            String excerpt = requireExcerpt(node, normalizedResume, "works");
            works.add(new Work(
                    text(node, "company"), text(node, "position"), text(node, "period"),
                    text(node, "summary"), excerpt));
            if (works.size() > MAX_WORKS) {
                throw new InvalidPayloadException("工作经历条数超出上限（" + MAX_WORKS + "）");
            }
        }

        List<Project> projects = new ArrayList<>();
        for (Object item : arrayOf(root, "projects")) {
            var node = asMap(item, "projects");
            String excerpt = requireExcerpt(node, normalizedResume, "projects");
            String name = text(node, "name");
            if (name == null || name.isBlank()) {
                throw new InvalidPayloadException("项目缺少 name");
            }
            projects.add(new Project(name, text(node, "role"), text(node, "period"),
                    stringList(node, "techStack"), text(node, "summary"), excerpt));
            if (projects.size() > MAX_PROJECTS) {
                throw new InvalidPayloadException("项目条数超出上限（" + MAX_PROJECTS + "）");
            }
        }

        List<Fact> facts = new ArrayList<>();
        Set<String> seen = new LinkedHashSet<>();
        for (Object item : arrayOf(root, "facts")) {
            var node = asMap(item, "facts");
            String category = text(node, "category");
            if (category == null || !CATEGORIES.contains(category)) {
                throw new InvalidPayloadException("事实类别非法：" + category);
            }
            String content = text(node, "content");
            if (content == null || content.isBlank()) {
                throw new InvalidPayloadException("事实内容为空");
            }
            String excerpt = requireExcerpt(node, normalizedResume, "facts");

            // 内容里出现的每个数字，都必须能在 excerpt 中找到（防编造 QPS/百分比/耗时/人数）
            var numbers = NUMBER.matcher(content);
            while (numbers.find()) {
                if (!excerpt.contains(numbers.group())) {
                    throw new InvalidPayloadException("事实包含原文中不存在的量化数据：" + numbers.group());
                }
            }
            // 同一条事实只保留一次（模型常重复输出）
            if (!seen.add(category + "\u0000" + content)) {
                continue;
            }
            facts.add(new Fact(category, content, text(node, "projectName"),
                    stringList(node, "techTerms"), excerpt));
            if (facts.size() > MAX_FACTS) {
                throw new InvalidPayloadException("事实条数超出上限（" + MAX_FACTS + "）");
            }
        }

        return new Payload(works, projects, facts);
    }

    // ---- 字段级校验 ----

    private static List<Object> arrayOf(java.util.Map<?, ?> root, String key) {
        Object value = root.get(key);
        if (value == null) {
            return List.of();
        }
        if (!(value instanceof List<?> list)) {
            throw new InvalidPayloadException(key + " 必须是数组");
        }
        return new ArrayList<>(list);
    }

    private static java.util.Map<?, ?> asMap(Object item, String scope) {
        if (!(item instanceof java.util.Map<?, ?> map)) {
            throw new InvalidPayloadException(scope + " 的元素必须是对象");
        }
        return map;
    }

    /** 取字符串字段：允许 null，但必须 ≤ MAX_TEXT。 */
    private static String text(java.util.Map<?, ?> node, String key) {
        Object value = node.get(key);
        if (value == null) {
            return null;
        }
        if (!(value instanceof String str)) {
            throw new InvalidPayloadException(key + " 必须是字符串或 null");
        }
        String trimmed = str.trim();
        if (trimmed.length() > MAX_TEXT) {
            throw new InvalidPayloadException(key + " 超出长度上限（" + MAX_TEXT + "）");
        }
        return trimmed.isEmpty() ? null : trimmed;
    }

    private static List<String> stringList(java.util.Map<?, ?> node, String key) {
        Object value = node.get(key);
        if (value == null) {
            return List.of();
        }
        if (!(value instanceof List<?> list)) {
            throw new InvalidPayloadException(key + " 必须是数组");
        }
        List<String> result = new ArrayList<>();
        for (Object element : list) {
            if (!(element instanceof String str)) {
                throw new InvalidPayloadException(key + " 的元素必须是字符串");
            }
            String trimmed = str.trim();
            if (!trimmed.isEmpty()) {
                if (trimmed.length() > MAX_TEXT) {
                    throw new InvalidPayloadException(key + " 的元素超出长度上限");
                }
                result.add(trimmed);
            }
        }
        return result;
    }

    /**
     * excerpt 必须是简历原文的连续片段（空白归一后比对）。
     *
     * <p>这是"来源可追溯"的**硬保证**：模型改写或凭空生成的片段都会在这里被拦下。
     */
    private static String requireExcerpt(java.util.Map<?, ?> node, String normalizedResume, String scope) {
        String excerpt = text(node, "excerpt");
        if (excerpt == null || excerpt.length() < MIN_EXCERPT) {
            throw new InvalidPayloadException(scope + " 缺少可定位的 excerpt（至少 " + MIN_EXCERPT + " 字）");
        }
        if (!normalizedResume.contains(normalizeForMatch(excerpt))) {
            throw new InvalidPayloadException(scope + " 的 excerpt 在简历原文中不存在（疑似改写或编造）");
        }
        return excerpt;
    }

    /**
     * 匹配用归一化：**移除全部空白**。
     *
     * <p>模型常在中文里插入空格或换行（"负责订单服务的  接口开发"），
     * 若只折叠空白仍会误判为"原文不存在"。去掉空白后比对，既能容忍排版差异，
     * 又能拦住真正的改写（删/换字）。
     */
    static String normalizeForMatch(String value) {
        return value == null ? "" : value.replaceAll("\\s+", "");
    }
}
