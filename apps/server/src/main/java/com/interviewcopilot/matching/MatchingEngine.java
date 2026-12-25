package com.interviewcopilot.matching;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.springframework.stereotype.Component;

/**
 * 简历 × JD 匹配引擎（TASK-073）。
 *
 * <p>**确定性算法**：不调用模型、不产生百分比。输入为岗位要求与事实信号，
 * 输出五状态、证据 fact_id 与缺口问题。状态规则（与 TASK-PLAN / ADR-022 对齐）：
 *
 * <ol>
 *   <li><b>MATCHED</b>：存在已确认（CONFIRMED）的匹配事实，且至少一条包含动作/场景
 *       （或为职责/难点/方案/成果/指标类事实）；</li>
 *   <li><b>PARTIALLY_MATCHED</b>：存在已确认的匹配事实，但只提到技能，缺少场景/动作；</li>
 *   <li><b>NEEDS_CONFIRMATION</b>：只有待确认（PENDING）的匹配事实，需用户先确认；</li>
 *   <li><b>USER_CONFIRMED_GAP</b>：没有可用事实，但存在用户已拒绝（REJECTED）的匹配事实
 *       ——用户明确否定了该说法，视为已确认缺口；已拒绝事实**不进入 fact_ids**；</li>
 *   <li><b>NOT_EVIDENCED</b>：没有任何可用或已拒绝的匹配事实（删除/推断/通用知识均不计）。</li>
 * </ol>
 *
 * <p>无证据时证据强度为 {@code null}（"无事实依据时不出分"）；`evidenceScore` 仅作内部
 * 证据强度使用，界面不得展示为百分比。
 *
 * <p>文案禁区：所有缺口问题都不得出现"不具备/不会/没有"等对候选人能力的断言，
 * 只陈述"资料中未找到证据"或"缺少具体场景"。
 */
@Component
public class MatchingEngine {

    public static final String STATUS_MATCHED = "MATCHED";
    public static final String STATUS_PARTIALLY_MATCHED = "PARTIALLY_MATCHED";
    public static final String STATUS_NOT_EVIDENCED = "NOT_EVIDENCED";
    public static final String STATUS_NEEDS_CONFIRMATION = "NEEDS_CONFIRMATION";
    public static final String STATUS_USER_CONFIRMED_GAP = "USER_CONFIRMED_GAP";

    private static final String CONFIRMED = "CONFIRMED";
    private static final String PENDING = "PENDING";
    private static final String REJECTED = "REJECTED";
    private static final String DELETED = "DELETED";

    /** 事实类别中天然带场景/职责信息的类别。 */
    private static final Set<String> SCENARIO_CATEGORIES = Set.of(
            "RESPONSIBILITY", "DIFFICULTY", "SOLUTION", "RESULT", "METRIC");

    /** 动作/场景词典（只用于判断"是否只是提及技能"）。 */
    private static final List<String> ACTION_WORDS = List.of(
            "使用", "负责", "主导", "参与", "实现", "优化", "设计", "开发", "搭建", "重构",
            "解决", "排查", "落地", "治理", "迁移", "接入", "编写", "构建", "提升", "降低",
            "减少", "增加", "支持", "维护", "部署", "监控", "分析", "推动", "协调", "管理",
            "制定", "完成", "上线", "产出");

    /** 只表达"要求/程度"的高频词，不作为匹配关键词。 */
    private static final Set<String> STOP_WORDS = Set.of(
            "要求", "熟悉", "精通", "掌握", "了解", "具备", "良好", "相关", "以上", "经验",
            "能力", "优先", "加分", "职责", "岗位", "我们", "可以", "以及", "或者", "并且",
            "具有", "善于", "能够", "任职", "资格", "工作", "年限", "项目经验", "良好沟通");

    /** 小而确定的同义词（ADR-022 的技术实体归一示例）。 */
    private static final Map<String, List<String>> SYNONYMS = Map.ofEntries(
            Map.entry("redis", List.of("缓存")),
            Map.entry("缓存", List.of("redis")),
            Map.entry("mysql", List.of("数据库")),
            Map.entry("数据库", List.of("mysql")),
            Map.entry("kafka", List.of("消息队列", "mq")),
            Map.entry("消息队列", List.of("kafka")),
            Map.entry("jvm", List.of("gc", "垃圾回收")),
            Map.entry("gc", List.of("jvm", "垃圾回收")),
            Map.entry("k8s", List.of("kubernetes")),
            Map.entry("kubernetes", List.of("k8s")),
            Map.entry("docker", List.of("容器")),
            Map.entry("容器", List.of("docker")));

    private static final Pattern ASCII_TOKEN = Pattern.compile("[a-z0-9][a-z0-9+#._-]*");
    private static final Pattern CJK_RUN = Pattern.compile("[\\u4e00-\\u9fff]+");
    private static final Pattern YEAR_TOKEN = Pattern.compile("\\d+(?:年|个月)");
    private static final Pattern REMOVABLE = Pattern.compile("[\\s，。；：、！？（）【】《》“”‘’·…—－,;:!?()\\[\\]{}<>\"']");

    /** 引擎入参：岗位要求。 */
    public record RequirementInput(
            long id, String category, String skill, String level, String evidenceHint, String confirmStatus) {
    }

    /** 引擎入参：事实信号。 */
    public record FactInput(
            long id, String category, String content, String techTerms,
            String confirmStatus, String sourceType) {
    }

    /** 引擎输出：单条要求的匹配结果。 */
    public record MatchItem(
            long requirementId,
            String category,
            String skill,
            String level,
            String evidenceHint,
            String status,
            List<Long> factIds,
            String gapQuestion,
            Double evidenceScore) {
    }

    /** 计算全部要求的匹配结果（顺序与入参要求一致）。 */
    public List<MatchItem> evaluate(List<RequirementInput> requirements, List<FactInput> facts) {
        List<RequirementInput> safeRequirements = requirements == null ? List.of() : requirements;
        List<FactInput> safeFacts = facts == null ? List.of() : facts;
        List<MatchItem> results = new ArrayList<>(safeRequirements.size());
        for (RequirementInput requirement : safeRequirements) {
            if (requirement == null) {
                continue;
            }
            results.add(evaluateOne(requirement, safeFacts));
        }
        return results;
    }

    private MatchItem evaluateOne(RequirementInput requirement, List<FactInput> facts) {
        Set<String> keywords = keywords(requirement.skill());
        List<FactInput> matching = new ArrayList<>();
        if (!keywords.isEmpty()) {
            for (FactInput fact : facts) {
                if (fact == null || !isUsableSource(fact) || DELETED.equals(fact.confirmStatus())) {
                    continue;
                }
                if (matchesFact(keywords, fact)) {
                    matching.add(fact);
                }
            }
        }

        List<FactInput> confirmed = matching.stream()
                .filter(fact -> CONFIRMED.equals(fact.confirmStatus()))
                .toList();
        List<FactInput> pending = matching.stream()
                .filter(fact -> PENDING.equals(fact.confirmStatus()))
                .toList();
        List<FactInput> rejected = matching.stream()
                .filter(fact -> REJECTED.equals(fact.confirmStatus()))
                .toList();

        if (!confirmed.isEmpty()) {
            // 证据充分性：确认事实里只要有一条带场景/动作（或属于职责/成果类）即视为 MATCHED
            boolean rich = confirmed.stream().anyMatch(this::hasScenario);
            List<Long> factIds = ids(confirmed);
            if (rich) {
                return item(requirement, STATUS_MATCHED, factIds, null, 1.0);
            }
            return item(requirement, STATUS_PARTIALLY_MATCHED, factIds,
                    partialGap(requirement.skill()), 0.5);
        }
        if (!pending.isEmpty()) {
            return item(requirement, STATUS_NEEDS_CONFIRMATION, ids(pending),
                    needsConfirmationGap(requirement.skill()), null);
        }
        if (!rejected.isEmpty()) {
            // 已拒绝的事实不作为证据；它只说明用户已经否定了这项经历。
            return item(requirement, STATUS_USER_CONFIRMED_GAP, List.of(),
                    userConfirmedGap(requirement.skill()), null);
        }
        return item(requirement, STATUS_NOT_EVIDENCED, List.of(),
                notEvidencedGap(requirement.skill()), null);
    }

    private MatchItem item(
            RequirementInput requirement,
            String status,
            List<Long> factIds,
            String gapQuestion,
            Double evidenceScore) {
        return new MatchItem(
                requirement.id(),
                requirement.category(),
                requirement.skill(),
                requirement.level(),
                requirement.evidenceHint(),
                status,
                factIds == null ? List.of() : List.copyOf(factIds),
                gapQuestion,
                evidenceScore);
    }

    private static List<Long> ids(List<FactInput> facts) {
        return facts.stream().map(FactInput::id).filter(Objects::nonNull).distinct().sorted().toList();
    }

    private static boolean isUsableSource(FactInput fact) {
        return !"AI_INFERRED".equals(fact.sourceType()) && !"GENERAL_KNOWLEDGE".equals(fact.sourceType());
    }

    /** 事实是否匹配要求关键词（content 或 tech_terms 中出现任一关键词）。 */
    private boolean matchesFact(Set<String> keywords, FactInput fact) {
        // 分两段匹配：若把 content 与 tech_terms 直接拼接，空格被去除后两个英文词会粘在一起，
        // 导致 token 边界判断误伤（例如 "熟悉 Kafka" + "Kafka" 变成 "…kafkakafka"）。
        String content = normalize(fact.content() == null ? "" : fact.content());
        String techTerms = normalize(fact.techTerms() == null ? "" : fact.techTerms());
        for (String keyword : keywords) {
            if (keyword.isEmpty()) {
                continue;
            }
            if (containsKeyword(content, keyword) || containsKeyword(techTerms, keyword)) {
                return true;
            }
        }
        return false;
    }

    private boolean hasScenario(FactInput fact) {
        if (fact.category() != null && SCENARIO_CATEGORIES.contains(fact.category())) {
            return true;
        }
        String content = normalize(fact.content() == null ? "" : fact.content());
        for (String action : ACTION_WORDS) {
            if (content.contains(action)) {
                return true;
            }
        }
        return false;
    }

    // ---------- 关键词提取 ----------

    /**
     * 从要求文本提取匹配关键词（包内可见便于单测）。
     *
     * <p>英文技术词按 token 提取（保留 C++/C#/node.js），中文按 2/3 字 n-gram 提取并过滤
     * 程度词；另补数字年限（如 3年）与规则内的同义词。
     */
    Set<String> keywords(String skill) {
        String raw = skill == null ? "" : skill.toLowerCase(Locale.ROOT);
        Set<String> result = new LinkedHashSet<>();

        Matcher ascii = ASCII_TOKEN.matcher(raw);
        while (ascii.find()) {
            String token = trimToken(ascii.group());
            if (!token.isEmpty() && !STOP_WORDS.contains(token) && !isLoneDigit(token)) {
                result.add(token);
            }
        }

        Matcher year = YEAR_TOKEN.matcher(raw);
        while (year.find()) {
            result.add(year.group());
        }

        Matcher cjk = CJK_RUN.matcher(raw);
        while (cjk.find()) {
            addCjkKeywords(cjk.group(), result);
        }

        // 去掉中英文混排后的整串（例如 "Spring Boot" -> springboot）用于短语匹配
        String normalized = normalize(raw);
        if (!normalized.isEmpty() && !normalized.equals(raw.replaceAll("\\s+", ""))) {
            if (!normalized.matches(".*[\\u4e00-\\u9fff].*") && normalized.length() >= 2) {
                result.add(normalized);
            }
        } else if (!normalized.isEmpty() && normalized.matches("[a-z0-9+#._-]+") && normalized.length() >= 2) {
            result.add(normalized);
        }

        for (String keyword : new ArrayList<>(result)) {
            for (String synonym : SYNONYMS.getOrDefault(keyword, List.of())) {
                if (!STOP_WORDS.contains(synonym)) {
                    result.add(synonym);
                }
            }
        }
        result.remove("");
        return result;
    }

    private static void addCjkKeywords(String run, Set<String> result) {
        if (run.length() >= 2 && run.length() <= 4 && !STOP_WORDS.contains(run)) {
            result.add(run);
        }
        for (int size = 2; size <= 3; size++) {
            for (int start = 0; start + size <= run.length(); start++) {
                String token = run.substring(start, start + size);
                if (!STOP_WORDS.contains(token)) {
                    result.add(token);
                }
            }
        }
    }

    private static String trimToken(String token) {
        int end = token.length();
        while (end > 0 && "._-".indexOf(token.charAt(end - 1)) >= 0) {
            end--;
        }
        return token.substring(0, end);
    }

    private static boolean isLoneDigit(String token) {
        return token.length() == 1 && Character.isDigit(token.charAt(0));
    }

    // ---------- 文本匹配 ----------

    private static String normalize(String raw) {
        return REMOVABLE.matcher(raw.toLowerCase(Locale.ROOT)).replaceAll("");
    }

    private static boolean containsKeyword(String normalizedText, String keyword) {
        if (keyword == null || keyword.isEmpty()) {
            return false;
        }
        if (isAsciiToken(keyword)) {
            int from = 0;
            while (true) {
                int index = normalizedText.indexOf(keyword, from);
                if (index < 0) {
                    return false;
                }
                int end = index + keyword.length();
                boolean leftOk = index == 0 || !isTokenChar(normalizedText.charAt(index - 1));
                boolean rightOk = end >= normalizedText.length() || !isTokenChar(normalizedText.charAt(end));
                if (leftOk && rightOk) {
                    return true;
                }
                from = index + 1;
            }
        }
        return normalizedText.contains(keyword);
    }

    private static boolean isAsciiToken(String keyword) {
        for (int i = 0; i < keyword.length(); i++) {
            char ch = keyword.charAt(i);
            if (ch > 127) {
                return false;
            }
        }
        return true;
    }

    private static boolean isTokenChar(char ch) {
        // 仅 ASCII 字母/数字/#/+ 属于英文 token；CJK 字符不能阻断中英混排匹配
        return (ch >= 'a' && ch <= 'z') || (ch >= 'A' && ch <= 'Z')
                || (ch >= '0' && ch <= '9') || ch == '+' || ch == '#';
    }

    // ---------- 缺口问题文案（禁用"不具备/不会"等能力断言）----------

    private static String partialGap(String skill) {
        String target = safeSkill(skill);
        return "关于「" + target + "」，资料中只提到相关技能，缺少具体场景。"
                + "请补充：你用「" + target + "」解决了什么问题、怎么做的、结果如何？";
    }

    private static String notEvidencedGap(String skill) {
        String target = safeSkill(skill);
        return "资料中尚未找到与「" + target + "」相关的经历证据。"
                + "如果你有相关实践，可以补充具体项目、你的职责与结果。";
    }

    private static String needsConfirmationGap(String skill) {
        String target = safeSkill(skill);
        return "资料中有与「" + target + "」相关的待确认内容。"
                + "请先确认这条经历是否属实，并补充你的具体职责与结果。";
    }

    private static String userConfirmedGap(String skill) {
        String target = safeSkill(skill);
        return "你已将与「" + target + "」相关的经历标记为不属实；"
                + "如后续有真实经历，可补充后重新匹配。";
    }

    private static String safeSkill(String skill) {
        String value = skill == null ? "" : skill.trim();
        return value.isEmpty() ? "该要求" : value;
    }
}
