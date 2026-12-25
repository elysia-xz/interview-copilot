package com.interviewcopilot.evidence;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.springframework.stereotype.Component;

/**
 * 事实核查器（TASK-078 / ADR-022 L5）。
 *
 * <p>**纯 Java 确定性代码**，不二次调用模型。按 C1–C5 顺序核验每条 claim：
 * <ul>
 *   <li>C1：PROJECT claim 缺 factId 或 fact 不存在 → UNSUPPORTED 并剥离；</li>
 *   <li>C2：fact 属于其他简历、REJECTED/DELETED、或 AI_INFERRED/GENERAL_KNOWLEDGE → UNSUPPORTED 并剥离；</li>
 *   <li>C3：要素校验（技术实体 / 动作强度 / 场景对象）——核心要素完全缺失时 UNSUPPORTED，
 *       部分缺失时 PARTIAL；</li>
 *   <li>C4：claim 中的数字在证据中找不到 → PARTIAL，并写 gap「资料中无此数据」；</li>
 *   <li>C5：敏感个人经历（职责/使用场景/成果/指标）缺少 CONFIRMED 证据 → PARTIAL；</li>
 *   <li>通用知识 claim 不校验、不引用 factId，标记 GENERAL。</li>
 * </ul>
 *
 * <p>C3 是**启发式**：存在假阴性（把真实陈述降级）是刻意取舍——宁可少说，不可编造。
 */
@Component
public class AnswerVerifier {

    private static final String CONFIRMED = "CONFIRMED";
    private static final String REJECTED = "REJECTED";
    private static final String DELETED = "DELETED";
    private static final String AI_INFERRED = "AI_INFERRED";
    private static final String GENERAL_KNOWLEDGE = "GENERAL_KNOWLEDGE";
    private static final String METRIC = "METRIC";

    private static final int MAX_CLAIM_TEXT = 500;

    /** 动作强度：数字越大越强；claim 的强度不得超过证据。 */
    private static final Map<String, Integer> ACTION_LEVELS = new LinkedHashMap<>();

    static {
        // 1：了解/学习/熟悉
        for (String word : List.of("了解", "学习", "接触", "熟悉", "掌握", "精通", "会", "懂")) {
            ACTION_LEVELS.put(word, 1);
        }
        // 2：使用/参与及结果词
        for (String word : List.of(
                "使用", "用过", "做过", "参与", "协助", "配合", "支持",
                "提升", "降低", "减少", "增加", "提高", "缩短", "节省", "改善", "增长", "达成")) {
            ACTION_LEVELS.put(word, 2);
        }
        // 3：负责/实现/设计
        for (String word : List.of(
                "负责", "实现", "开发", "优化", "重构", "解决", "排查", "搭建", "落地",
                "迁移", "部署", "治理", "完成", "上线", "产出", "编写", "构建", "分析",
                "设计", "管理", "推进", "推动")) {
            ACTION_LEVELS.put(word, 3);
        }
        // 4：主导/带领/架构
        for (String word : List.of("主导", "带领", "领导", "架构")) {
            ACTION_LEVELS.put(word, 4);
        }
    }

    /** 常见中文技术词（用于 C3 技术实体；不是完整词典，宁可严格）。 */
    private static final Set<String> CN_TECH_TERMS = Set.of(
            "缓存", "数据库", "消息队列", "分布式", "微服务", "高并发", "高可用", "性能优化",
            "服务治理", "容器化", "自动化测试", "持续集成", "持续交付", "领域驱动", "设计模式",
            "数据结构", "算法", "操作系统", "计算机网络", "多线程", "并发", "锁", "事务",
            "分库分表", "读写分离", "缓存击穿", "缓存雪崩", "缓存穿透", "限流", "降级", "熔断",
            "链路追踪", "监控告警", "日志", "网关", "负载均衡", "服务发现", "配置中心",
            "消息中间件", "搜索", "推荐", "定时任务", "异步", "序列化", "索引", "分页",
            "幂等", "重试", "事务一致性", "一致性", "可用性", "扩展性");

    /** 常见业务场景/对象（用于 C3 场景要素）。 */
    private static final Set<String> SCENARIO_TERMS = Set.of(
            "订单", "支付", "风控", "用户", "商品", "库存", "交易", "账务", "结算", "营销",
            "搜索", "推荐", "消息", "物流", "售后", "权限", "登录", "缓存", "数据库", "网关",
            "监控", "日志", "报表", "队列", "分库", "分表", "秒杀", "抢购", "对账", "退款",
            "金融", "电商", "保险", "银行", "医疗", "教育", "游戏", "社交", "财务", "会员",
            "优惠券", "支付系统", "订单系统", "交易系统", "账务系统", "风控系统", "电商系统");

    /** 固定同义词（与检索/匹配口径保持一致）。 */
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

    /** 英文泛词不作为技术实体。 */
    private static final Set<String> GENERIC_ENGLISH = Set.of(
            "the", "a", "an", "and", "or", "of", "to", "in", "on", "for", "with", "is", "are",
            "was", "were", "be", "been", "being", "do", "does", "did", "what", "how", "why",
            "when", "where", "which", "who", "this", "that", "these", "those", "it", "its",
            "as", "at", "by", "from", "about", "into", "project", "projects", "system", "systems",
            "user", "users", "service", "services", "application", "app", "backend", "frontend",
            "experience", "skill", "skills", "interview", "question", "answer", "use", "used",
            "using", "work", "worked");

    /** 无法确定性验证的泛化/修辞表述：命中即不得 SUPPORTED。 */
    private static final List<String> VAGUE_WORDS = List.of(
            "大幅提升", "显著提升", "显著优化", "大幅优化", "深度参与", "深入参与", "明显提升",
            "极大提升", "全面负责", "全面提升", "高效完成", "更好地", "非常熟悉", "极其熟悉",
            "充分理解", "熟练掌握", "擅长", "水平很高", "效果很好");

    private static final Pattern ASCII_TOKEN = Pattern.compile("[a-z0-9][a-z0-9+#._-]*");
    private static final Pattern CJK_RUN = Pattern.compile("[\\u4e00-\\u9fff]+");
    private static final Pattern NUMBER = Pattern.compile("\\d+(?:\\.\\d+)?");
    private static final Pattern REMOVABLE = Pattern.compile(
            "[\\s，。；：、！？（）【】《》“”‘’·…—－,;:!?()\\[\\]{}<>\"']");

    private final AnswerStateMachine stateMachine;

    public AnswerVerifier(AnswerStateMachine stateMachine) {
        this.stateMachine = stateMachine;
    }

    /**
     * 核验结构化回答。
     *
     * @param payload  模型输出解析结果
     * @param resumeId 当前简历 id
     * @param facts    本次可能引用的事实（按 id 索引）；不在 map 中的 id 视为不存在
     */
    public AnswerVerification verify(AnswerPayload payload, long resumeId, Map<Long, AnswerFactRow> facts) {
        return verify(payload, resumeId, facts, AnswerMode.STANDARD);
    }

    /** 带回答模式的核验（TASK-079）：PRINCIPLE 模式禁止个人经历陈述。 */
    public AnswerVerification verify(
            AnswerPayload payload, long resumeId, Map<Long, AnswerFactRow> facts, AnswerMode mode) {
        AnswerMode effectiveMode = mode == null ? AnswerMode.STANDARD : mode;
        if (payload == null) {
            return new AnswerVerification(
                    AnswerStatus.GENERAL_KNOWLEDGE, "", List.of(), List.of(), List.of(), List.of());
        }
        String markdown = payload.answerMarkdown() == null ? "" : payload.answerMarkdown();
        List<String> gaps = clean(payload.gaps());
        List<String> followUps = clean(payload.followUps());
        List<AnswerClaimCheck> checks = new ArrayList<>();
        Set<Long> usedFactIds = new LinkedHashSet<>();
        boolean hasKeptProjectClaim = false;
        boolean hasMetricEvidence = false;
        boolean hadStripped = false;

        List<AnswerClaim> claims = payload.claims() == null ? List.of() : payload.claims();
        for (AnswerClaim claim : claims) {
            if (claim == null) {
                continue;
            }
            if (claim.kind() != ClaimKind.PROJECT) {
                // GENERAL / null：不作为个人经历依据，也不允许借用 factId
                checks.add(new AnswerClaimCheck(
                        truncate(claim.text()), null, ClaimKind.GENERAL, ClaimSupport.GENERAL,
                        "通用知识，不作为个人经历依据", false));
                continue;
            }
            ProjectResult result;
            if (!effectiveMode.allowsPersonalExperience()) {
                // PRINCIPLE 模式：任何个人经历陈述都不得出现，按无依据处理并剥离
                result = new ProjectResult(
                        new AnswerClaimCheck(
                                truncate(claim.text()), claim.factId(), ClaimKind.PROJECT,
                                ClaimSupport.UNSUPPORTED,
                                "PRINCIPLE 模式禁止个人经历陈述", true),
                        null,
                        false);
            } else {
                result = verifyProject(claim, resumeId, facts);
            }
            checks.add(result.check());
            if (result.check().stripped()) {
                hadStripped = true;
                markdown = stripClaim(markdown, claim.text());
                continue;
            }
            if (result.check().support() != ClaimSupport.UNSUPPORTED) {
                hasKeptProjectClaim = true;
                if (result.check().factId() != null) {
                    usedFactIds.add(result.check().factId());
                }
                hasMetricEvidence |= result.metricEvidence();
            }
            if (result.gap() != null && !result.gap().isBlank()) {
                addGap(gaps, result.gap());
            }
        }

        if (hadStripped) {
            addGap(gaps, "已移除缺少可用证据的个人经历陈述");
        }
        if (hasKeptProjectClaim && !hasMetricEvidence) {
            addGap(gaps, "缺量化指标：资料中没有对应的性能数据");
        }

        List<ClaimVerdict> verdicts = checks.stream()
                .map(check -> new ClaimVerdict(check.kind(), check.support()))
                .toList();
        AnswerStatus status = stateMachine.evaluate(verdicts).status();
        List<Long> sortedFacts = usedFactIds.stream().sorted().toList();
        return new AnswerVerification(
                status,
                normalizeBlankLines(markdown),
                sortedFacts,
                List.copyOf(checks),
                List.copyOf(gaps),
                List.copyOf(followUps));
    }

    private ProjectResult verifyProject(AnswerClaim claim, long resumeId, Map<Long, AnswerFactRow> facts) {
        String text = claim.text();
        if (claim.factId() == null) {
            return unsupported(claim, "个人经历陈述缺少 factId（C1）");
        }
        AnswerFactRow fact = facts == null ? null : facts.get(claim.factId());
        if (fact == null) {
            return unsupported(claim, "引用的 factId 不存在（C1）");
        }
        if (fact.resumeId() != resumeId) {
            return unsupported(claim, "引用了其他简历的事实（C2）");
        }
        if (REJECTED.equals(fact.confirmStatus()) || DELETED.equals(fact.confirmStatus())) {
            return unsupported(claim, "引用了已失效或已拒绝的事实（C2）");
        }
        if (AI_INFERRED.equals(fact.sourceType()) || GENERAL_KNOWLEDGE.equals(fact.sourceType())) {
            return unsupported(claim, "引用的证据来源不可作为个人经历依据（C2）");
        }

        SemanticResult semantic = analyzeSemantic(text, fact);
        if (semantic.unsupported()) {
            return unsupported(claim, semantic.reason());
        }

        List<String> partialReasons = new ArrayList<>();
        String gap = null;
        if (semantic.partial()) {
            partialReasons.add(semantic.reason());
        }

        // C4：数字必须有据（不删句，强制标注）
        List<String> missingNumbers = missingNumbers(text, fact.content());
        if (!missingNumbers.isEmpty()) {
            partialReasons.add("数字缺少证据（C4）");
            gap = "资料中无此数据：" + String.join("、", missingNumbers);
        }

        // C5：敏感个人经历必须来自 CONFIRMED 证据
        if (!CONFIRMED.equals(fact.confirmStatus())) {
            if (semantic.sensitive()) {
                partialReasons.add("敏感个人经历缺少已确认证据（C5）");
            } else {
                partialReasons.add("引用的证据尚未确认");
            }
        }

        ClaimSupport support = partialReasons.isEmpty() ? ClaimSupport.SUPPORTED : ClaimSupport.PARTIAL;
        String reason = partialReasons.isEmpty() ? "通过 C1–C5" : String.join("；", partialReasons);
        return new ProjectResult(
                new AnswerClaimCheck(truncate(text), fact.id(), ClaimKind.PROJECT, support, reason, false),
                gap,
                hasMetricEvidence(fact));
    }

    private static ProjectResult unsupported(AnswerClaim claim, String reason) {
        return new ProjectResult(
                new AnswerClaimCheck(truncate(claim.text()), claim.factId(), ClaimKind.PROJECT,
                        ClaimSupport.UNSUPPORTED, reason, true),
                null,
                false);
    }

    private static String truncate(String text) {
        if (text == null) {
            return "";
        }
        String value = text.trim();
        return value.length() <= MAX_CLAIM_TEXT ? value : value.substring(0, MAX_CLAIM_TEXT);
    }

    // ---------- C3 语义支持校验 ----------

    private SemanticResult analyzeSemantic(String claimText, AnswerFactRow fact) {
        String claim = claimText == null ? "" : claimText.toLowerCase(Locale.ROOT);
        String factContent = normalize(fact.content());
        String factTerms = normalize(fact.techTerms());
        List<String> factTexts = List.of(factContent, factTerms);

        List<String> techs = extractTechEntities(claim);
        List<String> scenarios = new ArrayList<>();
        for (String scenario : SCENARIO_TERMS) {
            if (claim.contains(scenario)) {
                scenarios.add(scenario);
            }
        }
        int techMatched = 0;
        for (String tech : techs) {
            if (matchesTerm(tech, factTexts)) {
                techMatched++;
            }
        }
        int scenarioMatched = 0;
        for (String scenario : scenarios) {
            if (matchesTerm(scenario, List.of(factContent))) {
                scenarioMatched++;
            }
        }
        ActionResult action = actionLevel(claim, factContent);
        boolean sensitive = !techs.isEmpty() || !scenarios.isEmpty()
                || action.claimLevel() > 0 || !missingNumbers(claimText, fact.content()).isEmpty();

        if (techs.isEmpty() && scenarios.isEmpty()) {
            return new SemanticResult(true, false, "无法对齐技术、动作或场景要素（C3）", sensitive);
        }
        if ((!techs.isEmpty() && techMatched == 0)
                || (!scenarios.isEmpty() && scenarioMatched == 0)) {
            return new SemanticResult(true, false, "核心技术实体或业务场景未在证据中出现（C3）", sensitive);
        }
        if ((techMatched > 0 && techMatched < techs.size())
                || (scenarioMatched > 0 && scenarioMatched < scenarios.size())
                || (action.claimLevel() > 0 && action.factLevel() < action.claimLevel())) {
            return new SemanticResult(false, true,
                    "部分技术/场景/动作要素缺少证据支撑或动作强度不匹配（C3）", sensitive);
        }
        if (containsVague(claim)) {
            return new SemanticResult(false, true, "包含无法确定性验证的泛化表述（C3）", sensitive);
        }
        return new SemanticResult(false, false, "", sensitive);
    }

    private static List<String> extractTechEntities(String claim) {
        Set<String> result = new LinkedHashSet<>();
        Matcher ascii = ASCII_TOKEN.matcher(claim);
        while (ascii.find()) {
            String token = trimToken(ascii.group());
            if (token.length() >= 2 && !GENERIC_ENGLISH.contains(token) && !isLoneDigit(token)) {
                result.add(token);
            }
        }
        for (String cn : CN_TECH_TERMS) {
            if (claim.contains(cn)) {
                result.add(cn);
            }
        }
        return List.copyOf(result);
    }

    private static boolean matchesTerm(String term, List<String> texts) {
        List<String> candidates = new ArrayList<>();
        candidates.add(term);
        candidates.addAll(SYNONYMS.getOrDefault(term, List.of()));
        for (String candidate : candidates) {
            String normalizedCandidate = normalize(candidate);
            if (normalizedCandidate.isEmpty()) {
                continue;
            }
            for (String text : texts) {
                if (containsKeyword(text, normalizedCandidate)) {
                    return true;
                }
            }
        }
        return false;
    }

    private static ActionResult actionLevel(String claim, String factContent) {
        int claimLevel = 0;
        int factLevel = 0;
        for (Map.Entry<String, Integer> entry : ACTION_LEVELS.entrySet()) {
            if (claim.contains(entry.getKey())) {
                claimLevel = Math.max(claimLevel, entry.getValue());
            }
            if (factContent.contains(entry.getKey())) {
                factLevel = Math.max(factLevel, entry.getValue());
            }
        }
        return new ActionResult(claimLevel, factLevel);
    }

    private static boolean containsVague(String claim) {
        for (String word : VAGUE_WORDS) {
            if (claim.contains(word)) {
                return true;
            }
        }
        return false;
    }

    private static List<String> missingNumbers(String claimText, String factContent) {
        if (claimText == null || claimText.isBlank()) {
            return List.of();
        }
        String content = factContent == null ? "" : factContent;
        Set<String> missing = new LinkedHashSet<>();
        Matcher matcher = NUMBER.matcher(claimText);
        while (matcher.find()) {
            String number = matcher.group();
            if (!containsNumber(content, number)) {
                missing.add(number);
            }
        }
        return List.copyOf(missing);
    }

    private static boolean containsNumber(String content, String number) {
        Pattern pattern = Pattern.compile("(?<!\\d)" + Pattern.quote(number) + "(?!\\d)");
        return pattern.matcher(content).find();
    }

    private static boolean hasMetricEvidence(AnswerFactRow fact) {
        if (METRIC.equals(fact.category())) {
            return true;
        }
        String content = fact.content();
        return content != null && NUMBER.matcher(content).find();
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
            if (keyword.charAt(i) > 127) {
                return false;
            }
        }
        return true;
    }

    private static boolean isTokenChar(char ch) {
        // 只把 ASCII 字母/数字/#/+ 视为 token 边界；CJK 字符是中文相邻字符，不是英文 token 的一部分
        return (ch >= 'a' && ch <= 'z') || (ch >= 'A' && ch <= 'Z')
                || (ch >= '0' && ch <= '9') || ch == '+' || ch == '#';
    }

    private static String normalize(String raw) {
        return REMOVABLE.matcher((raw == null ? "" : raw).toLowerCase(Locale.ROOT)).replaceAll("");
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

    private static String stripClaim(String markdown, String claimText) {
        if (markdown == null || markdown.isEmpty() || claimText == null || claimText.isBlank()) {
            return markdown == null ? "" : markdown;
        }
        String claim = claimText.trim();
        String exact = markdown.replace(claim, "");
        if (!exact.equals(markdown)) {
            return exact;
        }
        // 兜底：按句切分，移除包含该 claim（归一化后）的句子
        String normalizedClaim = normalize(claim);
        if (normalizedClaim.isEmpty()) {
            return markdown;
        }
        String[] parts = markdown.split("(?<=[。！？!?；;\\n])");
        StringBuilder kept = new StringBuilder();
        for (String part : parts) {
            if (!normalize(part).contains(normalizedClaim)) {
                kept.append(part);
            }
        }
        return kept.length() == 0 ? markdown : kept.toString();
    }

    private static List<String> clean(List<String> values) {
        if (values == null) {
            return new ArrayList<>();
        }
        List<String> result = new ArrayList<>();
        for (String value : values) {
            if (value != null && !value.isBlank()) {
                result.add(value.trim());
            }
        }
        return result;
    }

    private static void addGap(List<String> gaps, String gap) {
        if (gap != null && !gap.isBlank() && !gaps.contains(gap)) {
            gaps.add(gap);
        }
    }

    private static String normalizeBlankLines(String markdown) {
        if (markdown == null) {
            return "";
        }
        return markdown.replaceAll("\\n{3,}", "\n\n").strip();
    }

    private record ActionResult(int claimLevel, int factLevel) {
    }

    private record SemanticResult(boolean unsupported, boolean partial, String reason, boolean sensitive) {
    }

    private record ProjectResult(AnswerClaimCheck check, String gap, boolean metricEvidence) {
    }
}
