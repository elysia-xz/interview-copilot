package com.interviewcopilot.evidence;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 证据检索的关键词抽取（TASK-076）。
 *
 * <p>输入是用户问题（不可信文本），输出用于 FTS5/LIKE 的关键词集合：
 * <ul>
 *   <li>英文/数字技术词按 token 保留（C++、C#、node.js、k8s 等）；</li>
 *   <li>中文按 2/3 字 n-gram 抽取，并过滤问句与程度词；</li>
 *   <li>补一组小而确定的同义词（Redis↔缓存、Kafka↔消息队列等）；</li>
 *   <li>最多 40 个关键词，避免长问题把 SQL 参数堆到不可控。</li>
 * </ul>
 * 该抽取只服务于证据召回；检索结果仍必须经过结构化过滤（resume/状态/来源）。
 */
public final class QueryKeywordExtractor {

    public static final int MAX_KEYWORDS = 40;

    private static final Pattern ASCII_TOKEN = Pattern.compile("[a-z0-9][a-z0-9+#._-]*");
    private static final Pattern CJK_RUN = Pattern.compile("[\\u4e00-\\u9fff]+");

    /** 问句套话：先整体移除，避免中文 n-gram 把"请介绍/如何/一下"当成技术词。 */
    private static final List<String> QUESTION_PHRASES = List.of(
            "请介绍一下", "请问一下", "请介绍", "介绍一下", "解释一下", "说明一下",
            "谈谈", "说说", "聊聊", "讲讲", "如何", "怎么", "什么", "为什么", "是否",
            "可以", "能够", "请问", "一下", "关于", "对于", "面试官", "面试", "问题",
            "经验", "项目");

    private static final Set<String> STOP_WORDS = Set.of(
            // 中文问句/程度词
            "的", "了", "吗", "呢", "吧", "啊", "我", "你", "他", "她", "它", "我们", "你们", "他们",
            "是", "在", "有", "和", "与", "及", "或", "以及", "但是", "如果", "那么", "也", "都", "很",
            "更", "最", "就", "还", "再", "先", "然后", "最后", "这个", "那个", "哪些", "哪个", "具体",
            "详细", "简单", "主要", "重点", "方面", "部分", "相关", "请", "请问", "介绍", "一下",
            "解释", "说明", "谈谈", "说说", "聊聊", "讲讲", "怎么", "如何", "什么", "为什么", "是否",
            "可以", "能够", "能", "会", "要", "想", "让", "从", "到", "中", "上", "下", "里", "关于",
            "对于", "面试", "问题", "问", "答", "工作", "经历", "经验", "项目", "技术", "能力", "要求",
            "岗位", "职责", "公司", "业务", "场景", "方法", "方案", "原理", "区别", "联系", "作用",
            "使用", "实现", "进行",
            // 英文问句停用词
            "the", "a", "an", "and", "or", "of", "to", "in", "on", "for", "with", "is", "are", "was",
            "were", "be", "been", "being", "do", "does", "did", "what", "how", "why", "when", "where",
            "which", "who", "whom", "whose", "this", "that", "these", "those", "it", "its", "as", "at",
            "by", "from", "about", "into", "through", "during", "before", "after", "above", "below",
            "between", "out", "off", "over", "under", "again", "further", "then", "once", "here",
            "there", "all", "any", "both", "each", "few", "more", "most", "other", "some", "such", "no",
            "nor", "not", "only", "own", "same", "so", "than", "too", "very", "can", "will", "just",
            "should", "now", "explain", "please", "tell", "me", "my", "your", "experience", "project",
            "projects", "skills", "skill", "interview", "question", "questions");

    /** 小而确定的同义词（与匹配引擎的口径保持一致）。 */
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

    private QueryKeywordExtractor() {
    }

    /** 抽取用于检索的关键词。空问题返回空集。 */
    public static Set<String> extract(String question) {
        if (question == null || question.isBlank()) {
            return Set.of();
        }
        String raw = question.toLowerCase(Locale.ROOT);
        String cleaned = raw;
        for (String phrase : QUESTION_PHRASES) {
            cleaned = cleaned.replace(phrase, " ");
        }
        LinkedHashSet<String> result = new LinkedHashSet<>();

        Matcher ascii = ASCII_TOKEN.matcher(cleaned);
        while (ascii.find()) {
            String token = trimToken(ascii.group());
            if (!token.isEmpty() && !STOP_WORDS.contains(token) && !isLoneDigit(token)) {
                result.add(token);
            }
        }

        Matcher cjk = CJK_RUN.matcher(cleaned);
        while (cjk.find()) {
            addCjkKeywords(cjk.group(), result);
        }

        for (String keyword : new ArrayList<>(result)) {
            for (String synonym : SYNONYMS.getOrDefault(keyword, List.of())) {
                if (!STOP_WORDS.contains(synonym)) {
                    result.add(synonym);
                }
            }
        }
        return limit(result);
    }

    /** 是否可作为 FTS5 查询词（纯 ASCII；中文在 unicode61 下分词不可靠，用 LIKE 兜底）。 */
    public static boolean isAsciiKeyword(String keyword) {
        if (keyword == null || keyword.isEmpty()) {
            return false;
        }
        for (int i = 0; i < keyword.length(); i++) {
            if (keyword.charAt(i) > 127) {
                return false;
            }
        }
        return true;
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

    private static Set<String> limit(Set<String> result) {
        if (result.size() <= MAX_KEYWORDS) {
            return result;
        }
        LinkedHashSet<String> limited = new LinkedHashSet<>();
        for (String keyword : result) {
            if (limited.size() >= MAX_KEYWORDS) {
                break;
            }
            limited.add(keyword);
        }
        return limited;
    }
}
