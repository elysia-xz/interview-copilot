package com.interviewcopilot.matching;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import org.springframework.stereotype.Service;

/**
 * 面试重点生成（TASK-075）。
 *
 * <p>从匹配结果推导面试准备重点，**不调用模型**，每项都能追溯到 `job_requirement`
 * （`requirementId` + `factIds`）。排序规则（优先级数值越小越靠前）：
 * <ol>
 *   <li>要求类别：MUST → NICE → EXPERIENCE → DOMAIN → SOFT；</li>
 *   <li>同类别内按状态：USER_CONFIRMED_GAP → NOT_EVIDENCED → NEEDS_CONFIRMATION →
 *       PARTIALLY_MATCHED → MATCHED；</li>
 *   <li>再按 requirementId 稳定排序。</li>
 * </ol>
 *
 * <p>优先级等级：MUST 恒为 HIGH；非 MUST 且状态非 MATCHED 为 MEDIUM；其余为 LOW。
 * 文案不使用"不具备/不会"等能力断言。
 */
@Service
public class InterviewFocusService {

    /** 单条面试重点。 */
    public record FocusItem(
            long requirementId,
            String category,
            String skill,
            String status,
            List<Long> factIds,
            int priority,
            String priorityLevel,
            String theme,
            String reason,
            String suggestedQuestion) {
    }

    /** 按优先级生成全部要求的面试重点（不截断，保证每条要求都可追溯）。 */
    public List<FocusItem> generate(List<MatchingEngine.MatchItem> items) {
        if (items == null || items.isEmpty()) {
            return List.of();
        }
        List<MatchingEngine.MatchItem> sorted = items.stream()
                .filter(java.util.Objects::nonNull)
                .sorted(Comparator
                        .comparingInt((MatchingEngine.MatchItem item) -> categoryRank(item.category()))
                        .thenComparingInt(item -> statusRank(item.status()))
                        .thenComparingLong(MatchingEngine.MatchItem::requirementId))
                .toList();

        List<FocusItem> focus = new ArrayList<>(sorted.size());
        int priority = 1;
        for (MatchingEngine.MatchItem item : sorted) {
            focus.add(new FocusItem(
                    item.requirementId(),
                    item.category(),
                    item.skill(),
                    item.status(),
                    item.factIds() == null ? List.of() : List.copyOf(item.factIds()),
                    priority++,
                    priorityLevel(item),
                    safeSkill(item.skill()),
                    reason(item),
                    question(item)));
        }
        return focus;
    }

    private static int categoryRank(String category) {
        if (category == null) {
            return 5;
        }
        return switch (category) {
            case "MUST" -> 0;
            case "NICE" -> 1;
            case "EXPERIENCE" -> 2;
            case "DOMAIN" -> 3;
            case "SOFT" -> 4;
            default -> 5;
        };
    }

    private static int statusRank(String status) {
        if (status == null) {
            return 5;
        }
        return switch (status) {
            case MatchingEngine.STATUS_USER_CONFIRMED_GAP -> 0;
            case MatchingEngine.STATUS_NOT_EVIDENCED -> 1;
            case MatchingEngine.STATUS_NEEDS_CONFIRMATION -> 2;
            case MatchingEngine.STATUS_PARTIALLY_MATCHED -> 3;
            case MatchingEngine.STATUS_MATCHED -> 4;
            default -> 5;
        };
    }

    private static String priorityLevel(MatchingEngine.MatchItem item) {
        if ("MUST".equals(item.category())) {
            return "HIGH";
        }
        if (!MatchingEngine.STATUS_MATCHED.equals(item.status())) {
            return "MEDIUM";
        }
        return "LOW";
    }

    private static String reason(MatchingEngine.MatchItem item) {
        String skill = safeSkill(item.skill());
        return switch (item.status() == null ? "" : item.status()) {
            case MatchingEngine.STATUS_MATCHED ->
                    "岗位要求「" + skill + "」已有可核对证据，建议准备具体做法、难点与结果。";
            case MatchingEngine.STATUS_PARTIALLY_MATCHED ->
                    "岗位要求「" + skill + "」只有部分证据，面试中可能需要补充具体场景与结果。";
            case MatchingEngine.STATUS_NOT_EVIDENCED ->
                    "岗位要求「" + skill + "」在资料中尚未找到经历证据，建议准备真实案例或如实说明。";
            case MatchingEngine.STATUS_NEEDS_CONFIRMATION ->
                    "岗位要求「" + skill + "」有相关待确认事实，建议先确认后再用于面试表达。";
            case MatchingEngine.STATUS_USER_CONFIRMED_GAP ->
                    "岗位要求「" + skill + "」的相关经历已被你标记为缺口，建议准备补齐方案或如实说明。";
            default ->
                    "岗位要求「" + skill + "」需要进一步核对匹配结果。";
        };
    }

    private static String question(MatchingEngine.MatchItem item) {
        if (item.gapQuestion() != null && !item.gapQuestion().isBlank()) {
            return item.gapQuestion();
        }
        String skill = safeSkill(item.skill());
        if (MatchingEngine.STATUS_MATCHED.equals(item.status())) {
            return "请结合真实项目说明你在「" + skill + "」上的具体做法、遇到的难点与结果。";
        }
        return "如果面试官问到「" + skill + "」，你会用哪个真实项目或经历来说明？";
    }

    private static String safeSkill(String skill) {
        String value = skill == null ? "" : skill.trim();
        return value.isEmpty() ? "该要求" : value;
    }
}
