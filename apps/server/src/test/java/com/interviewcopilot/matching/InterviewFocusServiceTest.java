package com.interviewcopilot.matching;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import org.junit.jupiter.api.Test;

import com.interviewcopilot.matching.InterviewFocusService.FocusItem;
import com.interviewcopilot.matching.MatchingEngine.MatchItem;

/**
 * UT-MATCH-003：面试重点生成（TASK-075）。
 *
 * <p>覆盖：优先级排序（类别 → 状态 → requirementId）、优先级等级、每项可追溯
 * `requirementId`、factIds 复制、缺口问题复用、空输入与文案禁用语。
 */
class InterviewFocusServiceTest {

    private final InterviewFocusService service = new InterviewFocusService();

    private static MatchItem item(
            long requirementId, String category, String skill, String status,
            List<Long> factIds, String gapQuestion) {
        return new MatchItem(requirementId, category, skill, null, null, status, factIds, gapQuestion, null);
    }

    @Test
    void generatesPrioritiesAndTraceableItemsForAllStatuses() {
        List<MatchItem> items = List.of(
                item(1, "MUST", "Redis", "MATCHED", List.of(11L), null),
                item(2, "MUST", "Go", "NOT_EVIDENCED", List.of(),
                        "资料中尚未找到与「Go」相关的经历证据。"),
                item(3, "NICE", "Kafka", "PARTIALLY_MATCHED", List.of(12L),
                        "关于「Kafka」，资料中只提到相关技能，缺少具体场景。"),
                item(4, "NICE", "Docker", "MATCHED", List.of(13L), null),
                item(5, "EXPERIENCE", "Python", "NEEDS_CONFIRMATION", List.of(14L),
                        "资料中有与「Python」相关的待确认内容。"),
                item(6, "SOFT", "沟通协作", "USER_CONFIRMED_GAP", List.of(),
                        "你已将与「沟通协作」相关的经历标记为不属实。"));

        List<FocusItem> focus = service.generate(items);

        // 类别内先按状态缺口/待确认/部分/有证据；MUST 的两个都在 NICE 前
        assertThat(focus).extracting(FocusItem::requirementId)
                .containsExactly(2L, 1L, 3L, 4L, 5L, 6L);
        assertThat(focus).extracting(FocusItem::priority)
                .containsExactly(1, 2, 3, 4, 5, 6);
        assertThat(focus).extracting(FocusItem::priorityLevel)
                .containsExactly("HIGH", "HIGH", "MEDIUM", "LOW", "MEDIUM", "MEDIUM");

        // 每项可追溯到 job_requirement（requirementId 来自输入且唯一）
        Map<Long, FocusItem> byId = focus.stream()
                .collect(Collectors.toMap(FocusItem::requirementId, value -> value));
        assertThat(byId.keySet()).containsExactlyInAnyOrder(1L, 2L, 3L, 4L, 5L, 6L);
        assertThat(byId.get(1L).factIds()).containsExactly(11L);
        assertThat(byId.get(1L).theme()).isEqualTo("Redis");

        // 有 gapQuestion 的复用；已匹配项给出深挖问题
        assertThat(byId.get(2L).suggestedQuestion()).contains("尚未找到");
        assertThat(byId.get(3L).suggestedQuestion()).contains("具体场景");
        assertThat(byId.get(1L).suggestedQuestion()).contains("具体做法");
        assertThat(byId.get(4L).suggestedQuestion()).contains("具体做法");

        for (FocusItem entry : focus) {
            assertThat(entry.reason()).isNotBlank().doesNotContain("不具备").doesNotContain("不会");
            assertThat(entry.suggestedQuestion()).isNotBlank().doesNotContain("不具备").doesNotContain("不会");
        }
    }

    @Test
    void emptyItemsProduceNoFocus() {
        assertThat(service.generate(List.of())).isEmpty();
        assertThat(service.generate(null)).isEmpty();
    }
}
