package com.interviewcopilot.interview;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

import org.springframework.stereotype.Component;

import com.interviewcopilot.evidence.AnswerFactRow;
import com.interviewcopilot.interview.dto.AnswerAnalysis;

/**
 * 候选人回答的四维确定性判定（TASK-082）。
 *
 * <p>**不调用模型**：按“正确性 / 深度 / 真实性 / 取舍”四个维度做可单测的启发式判断，
 * 输出 `CLEAR / VAGUE / WRONG`，用于决定下一轮是追问、纠偏还是推进下一题。
 * 启发式会有假阴性（把真实陈述判含糊）——这是刻意取舍：宁可多问一句，不放过含糊或错误。
 *
 * <ul>
 *   <li>正确性：回答否认了“已确认事实”中的技术/主题（如“我没用过 Redis”）→ WRONG（纠偏，
 *       引用已确认事实，不编造内容）；无已确认事实时否认不算错误。</li>
 *   <li>深度：回答过短或缺少具体做法/结果/取舍 → VAGUE。</li>
 *   <li>真实性：回答是否命中该主题的事实/技术词（GROUNDED / UNVERIFIED / NOT_APPLICABLE）。</li>
 *   <li>取舍：是否提及方案权衡/代价（PRESENT / MISSING）。</li>
 * </ul>
 */
@Component
public class InterviewAnswerAnalyzer {

    public static final String VERDICT_CLEAR = "CLEAR";
    public static final String VERDICT_VAGUE = "VAGUE";
    public static final String VERDICT_WRONG = "WRONG";

    public static final String CORRECTNESS_OK = "OK";
    public static final String CORRECTNESS_CONTRADICTION = "CONTRADICTION";
    public static final String CORRECTNESS_UNKNOWN = "UNKNOWN";

    public static final String DEPTH_SHALLOW = "SHALLOW";
    public static final String DEPTH_ADEQUATE = "ADEQUATE";

    public static final String AUTH_GROUNDED = "GROUNDED";
    public static final String AUTH_UNVERIFIED = "UNVERIFIED";
    public static final String AUTH_NOT_APPLICABLE = "NOT_APPLICABLE";

    public static final String TRADEOFF_PRESENT = "PRESENT";
    public static final String TRADEOFF_MISSING = "MISSING";

    private static final int VAGUE_MAX_CHARS = 20;
    private static final int VAGUE_PHRASE_MAX_CHARS = 80;
    private static final int MAX_FACT_QUOTE_CHARS = 120;

    private static final List<String> VAGUE_PHRASES = List.of(
            "还好", "还行", "大概", "可能吧", "应该吧", "差不多", "了解一点", "了解一些",
            "没怎么", "不太清楚", "不清楚", "不确定", "不知道", "忘了", "没做过",
            "没有经验", "不太会", "不太了解", "随便", "一般般", "略懂", "会一点",
            "接触过一点", "没有深入研究", "说不好", "看情况", "都可以");

    private static final List<String> ACTION_WORDS = List.of(
            "负责", "实现", "优化", "设计", "解决", "参与", "使用", "开发", "排查", "重构",
            "搭建", "落地", "主导", "提升", "降低", "减少", "增加", "分析", "推进", "完成",
            "编写", "部署", "迁移", "治理", "排查", "定位");

    private static final List<String> DETAIL_WORDS = List.of(
            "因为", "所以", "方案", "结果", "难点", "问题", "取舍", "对比", "原因", "背景");

    private static final List<String> TRADEOFF_WORDS = List.of(
            "取舍", "权衡", "代价", "缺点", "限制", "但是", "不过", "另一方面",
            "相比之下", "牺牲", "折中", "trade-off", "tradeoff");

    private static final List<String> DENIAL_VERBS = List.of(
            "用过", "做过", "接触过", "了解过", "学习过", "使用过", "参与过", "负责过",
            "有相关经验", "有经验", "会", "熟悉", "了解", "擅长", "清楚");

    private static final Set<String> GENERIC_SKILLS = Set.of(
            "", "综合能力", "项目经历", "该要求", "综合");

    /** 核验一条回答。facts 通常来自当前主问题的 factIds（可为空）。 */
    public AnswerAnalysis analyze(InterviewPlanItem topic, String answer, List<AnswerFactRow> facts) {
        String text = answer == null ? "" : answer.trim();
        String compact = text.replaceAll("\\s+", "");
        int length = compact.codePointCount(0, compact.length());
        List<AnswerFactRow> confirmed = confirmedFacts(facts);
        List<String> tokens = tokens(topic, confirmed);

        boolean contradiction = !confirmed.isEmpty() && hasConfirmedDenial(text, tokens);
        List<Long> referencedFactIds = new ArrayList<>();
        if (contradiction) {
            for (AnswerFactRow fact : confirmed) {
                referencedFactIds.add(fact.id());
            }
            referencedFactIds.sort(Long::compareTo);
        }

        boolean mentions = mentionsAnyToken(text, tokens);
        boolean depthAdequate = depthAdequate(text, length, mentions);
        boolean vaguePhrase = containsAny(compact, VAGUE_PHRASES);
        boolean tradeoff = containsAny(text.toLowerCase(Locale.ROOT), TRADEOFF_WORDS);

        String correctness = contradiction
                ? CORRECTNESS_CONTRADICTION
                : (mentions ? CORRECTNESS_OK : CORRECTNESS_UNKNOWN);
        String depth = depthAdequate ? DEPTH_ADEQUATE : DEPTH_SHALLOW;
        String authenticity = confirmed.isEmpty()
                ? AUTH_NOT_APPLICABLE
                : (contradiction ? AUTH_UNVERIFIED : (mentions ? AUTH_GROUNDED : AUTH_UNVERIFIED));
        String tradeoffState = tradeoff ? TRADEOFF_PRESENT : TRADEOFF_MISSING;

        String verdict;
        String reason;
        if (contradiction) {
            verdict = VERDICT_WRONG;
            reason = "回答与已确认的资料不一致，需要先澄清（引用事实 #"
                    + referencedFactIds.stream().map(String::valueOf).reduce((a, b) -> a + "、" + b).orElse("")
                    + "）。";
        } else if (length < VAGUE_MAX_CHARS) {
            verdict = VERDICT_VAGUE;
            reason = vaguePhrase
                    ? "回答偏简短且包含含糊表述，需要补充具体做法、难点或结果。"
                    : "回答偏简短，需要补充具体做法、难点或结果。";
        } else if (vaguePhrase && length < VAGUE_PHRASE_MAX_CHARS) {
            verdict = VERDICT_VAGUE;
            reason = "回答包含含糊表述，需要补充具体做法与依据。";
        } else if (!depthAdequate) {
            verdict = VERDICT_VAGUE;
            reason = "回答缺少可核对的细节（做法/方案/结果/取舍）。";
        } else {
            verdict = VERDICT_CLEAR;
            reason = "回答给出了具体做法或依据。";
        }

        return new AnswerAnalysis(
                verdict, correctness, depth, authenticity, tradeoffState, reason,
                List.copyOf(referencedFactIds));
    }

    /**
     * 生成追问/纠偏话术。
     *
     * @param confirmedFactContent 已确认事实的原文（纠偏时引用，避免编造）；可为 null
     */
    public String followUpText(
            InterviewPlanItem topic, AnswerAnalysis analysis, int followUpNo, String confirmedFactContent) {
        String label = label(topic);
        if (VERDICT_WRONG.equals(analysis == null ? null : analysis.verdict())) {
            String factPart = confirmedFactContent == null || confirmedFactContent.isBlank()
                    ? "你的资料中已有可核对的经历"
                    : "你的资料中已确认「" + truncate(confirmedFactContent, MAX_FACT_QUOTE_CHARS) + "」";
            return "先更正一下：" + factPart + "。请按真实经历重新说明你在「" + label + "」上的做法。";
        }
        return switch (followUpNo) {
            case 2 -> "再往深一点：当时为什么选择这个方案？有没有考虑过其他方案或代价？";
            case 3 -> "最后确认一下：这件事的结果如何？如果有可核对的量化数据，请一并说明。";
            default -> "能具体说说你在「" + label + "」上的实际做法吗？比如你负责的部分、采用的方案和遇到的问题。";
        };
    }

    // ------------------------------------------------------------------

    private static List<AnswerFactRow> confirmedFacts(List<AnswerFactRow> facts) {
        List<AnswerFactRow> result = new ArrayList<>();
        if (facts == null) {
            return result;
        }
        for (AnswerFactRow fact : facts) {
            if (fact == null) {
                continue;
            }
            if ("CONFIRMED".equals(fact.confirmStatus())
                    && !"AI_INFERRED".equals(fact.sourceType())
                    && !"GENERAL_KNOWLEDGE".equals(fact.sourceType())) {
                result.add(fact);
            }
        }
        return result;
    }

    private static List<String> tokens(InterviewPlanItem topic, List<AnswerFactRow> confirmed) {
        Set<String> tokens = new LinkedHashSet<>();
        String skill = topic == null ? "" : (topic.skill() == null ? "" : topic.skill().trim());
        if (!GENERIC_SKILLS.contains(skill)) {
            tokens.add(skill);
        }
        for (AnswerFactRow fact : confirmed) {
            if (fact.techTerms() == null) {
                continue;
            }
            for (String part : fact.techTerms().split("[,，、;；\\s]+")) {
                String value = part.trim();
                if (!value.isEmpty()) {
                    tokens.add(value);
                }
            }
        }
        return List.copyOf(tokens);
    }

    private static boolean hasConfirmedDenial(String text, List<String> tokens) {
        if (text.isEmpty() || tokens.isEmpty()) {
            return false;
        }
        String verbs = String.join("|", DENIAL_VERBS.stream().map(Pattern::quote).toList());
        String denial = "(?:没有|没|不太|不|从未|并未)";
        for (String token : tokens) {
            String tokenPattern = tokenRegex(token);
            String after = denial + "\\s*(?:" + verbs + ")[^。；;，,]{0,12}" + tokenPattern;
            String before = tokenPattern + "[^。；;，,]{0,8}" + denial + "\\s*(?:" + verbs + ")";
            if (Pattern.compile(after, Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE).matcher(text).find()
                    || Pattern.compile(before, Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE).matcher(text).find()) {
                return true;
            }
        }
        return false;
    }

    private static boolean mentionsAnyToken(String text, List<String> tokens) {
        if (text.isEmpty()) {
            return false;
        }
        for (String token : tokens) {
            if (Pattern.compile(tokenRegex(token), Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE)
                    .matcher(text).find()) {
                return true;
            }
        }
        return false;
    }

    private static String tokenRegex(String token) {
        String quoted = Pattern.quote(token);
        boolean ascii = token.chars().allMatch(ch -> ch < 128);
        return ascii ? "(?<![A-Za-z0-9])" + quoted + "(?![A-Za-z0-9])" : quoted;
    }

    private static boolean depthAdequate(String text, int length, boolean mentionsTokens) {
        if (length < VAGUE_MAX_CHARS) {
            return false;
        }
        if (mentionsTokens || patternDigit(text) || containsAny(text, ACTION_WORDS)
                || containsAny(text, DETAIL_WORDS)) {
            return true;
        }
        return false;
    }

    private static boolean patternDigit(String text) {
        for (int i = 0; i < text.length(); i++) {
            if (Character.isDigit(text.charAt(i))) {
                return true;
            }
        }
        return false;
    }

    private static boolean containsAny(String text, List<String> words) {
        String lower = text.toLowerCase(Locale.ROOT);
        for (String word : words) {
            if (lower.contains(word.toLowerCase(Locale.ROOT))) {
                return true;
            }
        }
        return false;
    }

    private static String label(InterviewPlanItem topic) {
        if (topic == null) {
            return "这个问题";
        }
        String skill = topic.skill() == null ? "" : topic.skill().trim();
        if (!GENERIC_SKILLS.contains(skill)) {
            return skill;
        }
        String theme = topic.theme() == null ? "" : topic.theme().trim();
        if (!theme.isEmpty()) {
            return theme;
        }
        return "这个问题";
    }

    private static String truncate(String value, int max) {
        String text = value.trim();
        return text.length() <= max ? text : text.substring(0, max) + "…";
    }
}
