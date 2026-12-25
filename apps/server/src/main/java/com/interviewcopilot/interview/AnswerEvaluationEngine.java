package com.interviewcopilot.interview;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

import org.springframework.stereotype.Component;

import com.interviewcopilot.interview.dto.EvaluationDimensionResult;

/**
 * 证据化回答评价引擎（TASK-088 / D5）。
 *
 * <p>**确定性、不调用模型、不输出总分/百分比**：按五个维度分别给出 1–5 分或“拒评（null）”。
 * 每个有分数的维度都必须附 `quote` —— **逐字来自被评价回答的句子**；找不到可引用依据就不给分。
 * 启发式可能误降分（宁可少给分，不可无依据给分）。
 */
@Component
public class AnswerEvaluationEngine {

    public static final String TECH_ACCURACY = "TECH_ACCURACY";
    public static final String TECH_DEPTH = "TECH_DEPTH";
    public static final String PROJECT_EXPRESSION = "PROJECT_EXPRESSION";
    public static final String LOGIC = "LOGIC";
    public static final String JD_COVERAGE = "JD_COVERAGE";

    private static final List<String> TECH_WORDS = List.of(
            "redis", "kafka", "mysql", "jvm", "spring", "java", "python", "go", "docker", "k8s",
            "缓存", "数据库", "消息队列", "分布式", "微服务", "高并发", "并发", "锁", "事务", "索引",
            "算法", "数据结构", "网络", "操作系统", "线程", "gc", "垃圾回收", "分库分表", "限流",
            "熔断", "降级", "幂等", "一致性", "可用性", "架构", "协议", "http", "https", "tcp", "udp",
            "sql", "nosql", "mongodb", "elasticsearch", "es", "nginx", "linux", "容器");
    private static final List<String> DEPTH_WORDS = List.of(
            "为什么", "原理", "机制", "因为", "底层", "取舍", "边界", "对比", "方案", "设计",
            "如何避免", "如何解决", "步骤", "流程", "原因", "实现方式");
    private static final List<String> TRADEOFF_WORDS = List.of(
            "取舍", "权衡", "代价", "缺点", "限制", "但是", "不过", "另一方面", "折中", "牺牲");
    private static final List<String> ACTION_WORDS = List.of(
            "负责", "主导", "实现", "开发", "优化", "设计", "重构", "解决", "搭建", "落地",
            "排查", "参与", "使用", "编写", "部署", "迁移", "上线", "推进", "完成", "分析");
    private static final List<String> RESULT_WORDS = List.of(
            "结果", "提升", "降低", "减少", "增加", "达成", "上线", "产出", "节省", "缩短", "解决");
    private static final List<String> LOGIC_WORDS = List.of(
            "首先", "其次", "然后", "因为", "所以", "因此", "但是", "不过", "一方面", "另一方面",
            "第一", "第二", "第三", "步骤", "原因", "总结", "最后", "同时", "此外");
    private static final Pattern NUMBER = Pattern.compile("\\d+");

    /** 评价结果（维度列表 + 是否全部拒评）。 */
    public record EngineResult(List<EvaluationDimensionResult> dimensions, boolean refused) {
    }

    public EngineResult evaluate(String answer, List<String> jobSkills) {
        String text = answer == null ? "" : answer.trim();
        String lower = text.toLowerCase(Locale.ROOT);
        String compact = text.replaceAll("\\s+", "");
        List<String> sentences = sentences(text);
        List<String> skills = jobSkills == null ? List.of() : jobSkills.stream()
                .filter(s -> s != null && !s.isBlank())
                .map(String::trim)
                .distinct()
                .toList();

        List<EvaluationDimensionResult> results = new ArrayList<>();
        results.add(techAccuracy(text, lower, sentences));
        results.add(techDepth(text, lower, sentences, compact.length()));
        results.add(projectExpression(text, sentences, compact.length()));
        results.add(logic(text, sentences));
        results.add(jdCoverage(lower, sentences, skills));

        boolean refused = results.stream().allMatch(r -> r.score() == null);
        return new EngineResult(results, refused);
    }

    private static EvaluationDimensionResult techAccuracy(
            String text, String lower, List<String> sentences) {
        List<String> found = new ArrayList<>();
        for (String word : TECH_WORDS) {
            if (lower.contains(word.toLowerCase(Locale.ROOT))) {
                found.add(word);
            }
        }
        String quote = quoteWithAny(sentences, TECH_WORDS);
        if (quote == null) {
            return refused(TECH_ACCURACY, "技术准确性", "回答未提供可引用的技术依据，本维度不予评分");
        }
        int score = 3;
        if (found.size() >= 2) {
            score += 1;
        }
        if (NUMBER.matcher(text).find()) {
            score += 1;
        }
        return scored(TECH_ACCURACY, "技术准确性", Math.min(5, score),
                "回答提及可核对的技术实体（" + String.join("、", found.stream().limit(3).toList())
                        + "），按回答中的技术要素与原话引用给出分数", quote);
    }

    private static EvaluationDimensionResult techDepth(
            String text, String lower, List<String> sentences, int chars) {
        String quote = quoteWithAny(sentences, DEPTH_WORDS);
        if (quote == null || chars < 12) {
            return refused(TECH_DEPTH, "技术深度", "回答未给出原理/机制/取舍等可引用依据，本维度不予评分");
        }
        int depthHits = countHits(lower, DEPTH_WORDS);
        boolean tradeoff = containsAny(lower, TRADEOFF_WORDS);
        int score = 2;
        if (depthHits >= 1) {
            score += 1;
        }
        if (depthHits >= 2) {
            score += 1;
        }
        if (tradeoff) {
            score += 1;
        }
        return scored(TECH_DEPTH, "技术深度", Math.max(1, Math.min(5, score)),
                "回答阐述了原理/机制或取舍（引用原话）；按深度要素计分", quote);
    }

    private static EvaluationDimensionResult projectExpression(
            String text, List<String> sentences, int chars) {
        String quote = quoteWithAny(sentences, ACTION_WORDS);
        if (quote == null) {
            quote = quoteWithAny(sentences, RESULT_WORDS);
        }
        if (quote == null || chars < 8) {
            return refused(PROJECT_EXPRESSION, "项目表达", "回答未描述具体行动或结果，本维度不予评分");
        }
        String lower = text.toLowerCase(Locale.ROOT);
        int score = 1;
        if (containsAny(lower, ACTION_WORDS)) {
            score += 1;
        }
        if (containsAny(lower, RESULT_WORDS) || NUMBER.matcher(text).find()) {
            score += 1;
        }
        if (chars >= 30) {
            score += 1;
        }
        return scored(PROJECT_EXPRESSION, "项目表达", Math.max(1, Math.min(5, score)),
                "回答包含具体行动/结果表述（引用原话）；按行动与结果要素计分", quote);
    }

    private static EvaluationDimensionResult logic(String text, List<String> sentences) {
        String quote = quoteWithAny(sentences, LOGIC_WORDS);
        boolean structured = sentences.size() >= 2;
        if (quote == null && structured) {
            for (String sentence : sentences) {
                if (sentence.replaceAll("\\s+", "").length() >= 8) {
                    quote = sentence;
                    break;
                }
            }
        }
        if (quote == null) {
            return refused(LOGIC, "逻辑清晰", "回答缺少可引用的逻辑结构或层次，本维度不予评分");
        }
        String lower = text.toLowerCase(Locale.ROOT);
        int logicHits = countHits(lower, LOGIC_WORDS);
        int score = 1;
        if (logicHits >= 1) {
            score += 1;
        }
        if (structured) {
            score += 1;
        }
        if (logicHits >= 2) {
            score += 1;
        }
        return scored(LOGIC, "逻辑清晰", Math.max(1, Math.min(5, score)),
                "回答使用了因果/递进或分点结构（引用原话）；按结构要素计分", quote);
    }

    private static EvaluationDimensionResult jdCoverage(
            String lower, List<String> sentences, List<String> skills) {
        if (skills.isEmpty()) {
            return refused(JD_COVERAGE, "JD 覆盖", "本场未绑定岗位要求或要求为空，本维度不予评分");
        }
        List<String> matched = new ArrayList<>();
        for (String skill : skills) {
            if (containsSkill(lower, skill)) {
                matched.add(skill);
            }
        }
        if (matched.isEmpty()) {
            return refused(JD_COVERAGE, "JD 覆盖", "回答未涉及任何岗位要求关键词，本维度不予评分");
        }
        String quote = null;
        for (String sentence : sentences) {
            String sentenceLower = sentence.toLowerCase(Locale.ROOT);
            if (matched.stream().anyMatch(skill -> containsSkill(sentenceLower, skill))) {
                quote = sentence;
                break;
            }
        }
        if (quote == null) {
            return refused(JD_COVERAGE, "JD 覆盖", "回答未提供可引用的岗位要求对应句，本维度不予评分");
        }
        int score = 3;
        if (matched.size() >= 2) {
            score += 1;
        }
        if (containsAny(lower, ACTION_WORDS)) {
            score += 1;
        }
        return scored(JD_COVERAGE, "JD 覆盖", Math.max(1, Math.min(5, score)),
                "回答覆盖岗位要求（" + String.join("、", matched.stream().limit(3).toList())
                        + "）的对应表述（引用原话）", quote);
    }

    // ---------- helpers ----------

    private static List<String> sentences(String text) {
        List<String> result = new ArrayList<>();
        if (text == null || text.isBlank()) {
            return result;
        }
        for (String part : text.split("(?<=[。！？!?；;\\n])")) {
            String sentence = part.trim();
            if (!sentence.isEmpty()) {
                result.add(sentence);
            }
        }
        return result;
    }

    private static String quoteWithAny(List<String> sentences, List<String> words) {
        for (String sentence : sentences) {
            String lower = sentence.toLowerCase(Locale.ROOT);
            if (containsAny(lower, words)) {
                return sentence;
            }
        }
        return null;
    }

    private static boolean containsAny(String lower, List<String> words) {
        for (String word : words) {
            if (lower.contains(word.toLowerCase(Locale.ROOT))) {
                return true;
            }
        }
        return false;
    }

    private static int countHits(String lower, List<String> words) {
        int hits = 0;
        for (String word : words) {
            if (lower.contains(word.toLowerCase(Locale.ROOT))) {
                hits++;
            }
        }
        return hits;
    }

    private static boolean containsSkill(String lower, String skill) {
        String target = skill.toLowerCase(Locale.ROOT);
        if (target.isEmpty()) {
            return false;
        }
        boolean ascii = target.chars().allMatch(ch -> ch < 128);
        if (!ascii) {
            return lower.contains(target);
        }
        return Pattern.compile("(?<![a-z0-9])" + Pattern.quote(target) + "(?![a-z0-9])")
                .matcher(lower).find();
    }

    private static EvaluationDimensionResult scored(
            String dimension, String label, int score, String rationale, String quote) {
        return new EvaluationDimensionResult(dimension, label, score, rationale, quote);
    }

    private static EvaluationDimensionResult refused(String dimension, String label, String rationale) {
        return new EvaluationDimensionResult(dimension, label, null, rationale, null);
    }
}
