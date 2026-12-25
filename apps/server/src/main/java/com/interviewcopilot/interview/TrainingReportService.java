package com.interviewcopilot.interview;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import com.interviewcopilot.chat.MessageService;
import com.interviewcopilot.chat.dto.MessageResponse;
import com.interviewcopilot.common.error.BusinessException;
import com.interviewcopilot.common.error.ErrorCode;
import com.interviewcopilot.interview.dto.EvaluationDimensionResult;
import com.interviewcopilot.interview.dto.TrainingReportResponse;
import com.interviewcopilot.interview.dto.TrainingReportResponse.BlindSpot;
import com.interviewcopilot.interview.dto.TrainingReportResponse.Gap;
import com.interviewcopilot.interview.dto.TrainingReportResponse.NextRoundTopic;
import com.interviewcopilot.interview.dto.TrainingReportResponse.Suggestion;
import com.interviewcopilot.interview.dto.TrainingReportResponse.TurnEvaluation;
import com.interviewcopilot.interview.entity.InterviewSession;
import com.interviewcopilot.interview.repository.InterviewSessionMapper;

/**
 * 单场训练报告生成（TASK-089）。
 *
 * <p>**确定性、不调用模型、不虚构**：仅消费已保存的 `interview_evaluation`（TASK-088）与回答原话。
 * 盲区只来自实际低分（score ≤ 2）维度并附 quote；缺口来自拒评维度或未覆盖岗位要求；
 * 不输出总分/百分比/趋势。空场次或无评价时给出明确提示而不是编造内容。
 */
@Service
public class TrainingReportService {

    private static final Map<String, String> THEMES = Map.of(
            "TECH_ACCURACY", "技术要点准确性",
            "TECH_DEPTH", "技术原理与取舍",
            "PROJECT_EXPRESSION", "项目行动与结果表达",
            "LOGIC", "回答结构与逻辑",
            "JD_COVERAGE", "岗位要求覆盖");

    private static final Map<String, String> ACTIONS = Map.of(
            "TECH_ACCURACY", "重述关键技术的定义与适用场景，并逐条对照资料确认真实性。",
            "TECH_DEPTH", "针对该主题用“结论 → 为什么/原理 → 取舍/边界”重写回答。",
            "PROJECT_EXPRESSION", "用“背景-行动-结果”重写回答，明确你的职责与可核对的成果。",
            "LOGIC", "用“首先/其次/最后”或编号结构重写回答，一句话只表达一个要点。",
            "JD_COVERAGE", "为本岗位要求准备一个真实案例，明确说明你的职责与结果。");

    private final InterviewSessionMapper interviewMapper;
    private final MessageService messageService;
    private final JdbcTemplate jdbc;

    public TrainingReportService(
            InterviewSessionMapper interviewMapper,
            MessageService messageService,
            JdbcTemplate jdbc) {
        this.interviewMapper = interviewMapper;
        this.messageService = messageService;
        this.jdbc = jdbc;
    }

    public TrainingReportResponse report(long interviewId) {
        InterviewSession session = interviewMapper.findById(interviewId);
        if (session == null) {
            throw new BusinessException(ErrorCode.COMMON_NOT_FOUND, "面试会话不存在");
        }
        String userRole = session.getUserRole() == null ? "CANDIDATE" : session.getUserRole();
        String evaluatedRole = "INTERVIEWER".equals(userRole) ? "assistant" : "user";
        int answeredTurns = (int) messageService.list(session.getSessionId(), null).stream()
                .filter(m -> m != null && "COMPLETED".equals(m.status())
                        && evaluatedRole.equals(m.role())
                        && m.content() != null && !m.content().isBlank())
                .count();

        List<Map<String, Object>> rows = jdbc.queryForList("""
                SELECT turn_no, dimension, score, rationale, quote
                FROM interview_evaluation WHERE interview_id = ?
                ORDER BY turn_no, id
                """, interviewId);
        if (rows.isEmpty()) {
            String notice = answeredTurns == 0
                    ? "本场还没有可评价的回答，尚不能生成训练报告。请先完成回答并生成评价。"
                    : "本场有回答但尚未生成评价，请先调用评价接口后再查看报告。";
            return new TrainingReportResponse(interviewId, chatTitle(session.getSessionId()), userRole,
                    session.getStatus(), 0, true, notice, List.of(), List.of(), List.of(),
                    List.of(), List.of());
        }

        Map<Integer, List<EvaluationDimensionResult>> byTurn = new LinkedHashMap<>();
        for (Map<String, Object> row : rows) {
            int turnNo = row.get("turn_no") == null ? 0 : ((Number) row.get("turn_no")).intValue();
            String dimension = String.valueOf(row.get("dimension"));
            Integer score = row.get("score") == null ? null : ((Number) row.get("score")).intValue();
            String rationale = row.get("rationale") == null ? null : String.valueOf(row.get("rationale"));
            String quote = row.get("quote") == null ? null : String.valueOf(row.get("quote"));
            byTurn.computeIfAbsent(turnNo, k -> new ArrayList<>())
                    .add(new EvaluationDimensionResult(dimension, label(dimension), score, rationale, quote));
        }
        List<String> jobSkills = jobSkills(session.getJobId());
        List<TurnEvaluation> evaluations = byTurn.entrySet().stream()
                .map(entry -> new TurnEvaluation(entry.getKey(), List.copyOf(entry.getValue())))
                .toList();

        List<BlindSpot> blindSpots = new ArrayList<>();
        List<Gap> gaps = new ArrayList<>();
        Map<String, String> issueReasons = new LinkedHashMap<>();
        for (Map.Entry<Integer, List<EvaluationDimensionResult>> entry : byTurn.entrySet()) {
            int turnNo = entry.getKey();
            boolean allUnscored = entry.getValue().stream().allMatch(d -> d.score() == null);
            if (allUnscored) {
                gaps.add(new Gap("回答依据", "第 " + turnNo + " 轮回答缺少可引用依据，无法评价；请补充具体做法后再练习。"));
                issueReasons.putIfAbsent("回答依据", "第 " + turnNo + " 轮缺少可引用依据");
            }
            for (EvaluationDimensionResult dimension : entry.getValue()) {
                if (dimension.score() != null && dimension.score() <= 2) {
                    String topic = THEMES.getOrDefault(dimension.dimension(), dimension.label());
                    blindSpots.add(new BlindSpot(topic, dimension.dimension(), dimension.score(),
                            dimension.quote(), "第 " + turnNo + " 轮「" + dimension.label()
                            + "」仅 " + dimension.score() + "/5 分：" + dimension.rationale()));
                    issueReasons.putIfAbsent(topic, "第 " + turnNo + " 轮「" + dimension.label()
                            + "」得分较低，需要针对性练习");
                } else if (dimension.score() == null && !allUnscored) {
                    String topic = "JD_COVERAGE".equals(dimension.dimension())
                            ? "岗位要求覆盖"
                            : THEMES.getOrDefault(dimension.dimension(), dimension.label());
                    gaps.add(new Gap(topic, "第 " + turnNo + " 轮：" + dimension.rationale()));
                    issueReasons.putIfAbsent(topic, "第 " + turnNo + " 轮「" + dimension.label() + "」未找到可引用依据");
                }
            }
        }
        // 岗位要求未覆盖：有岗位但所有 JD_COVERAGE 均拒评
        if (!jobSkills.isEmpty() && byTurn.values().stream()
                .flatMap(List::stream)
                .noneMatch(d -> "JD_COVERAGE".equals(d.dimension()) && d.score() != null)) {
            gaps.add(new Gap("岗位要求覆盖",
                    "本场回答尚未覆盖岗位要求（" + String.join("、", jobSkills.stream().limit(5).toList())
                            + "）；请准备对应的真实案例。"));
            issueReasons.putIfAbsent("岗位要求覆盖", "未覆盖岗位要求关键词");
        }

        List<Suggestion> suggestions = new ArrayList<>();
        int order = 1;
        Set<String> suggestedTopics = new LinkedHashSet<>();
        for (BlindSpot blindSpot : blindSpots) {
            if (!suggestedTopics.add(blindSpot.topic())) {
                continue;
            }
            suggestions.add(new Suggestion(order++, blindSpot.topic(),
                    ACTIONS.getOrDefault(blindSpot.dimension(), "围绕该主题补充可引用的真实案例并复述。"),
                    issueReasons.getOrDefault(blindSpot.topic(), "该维度得分较低")));
        }
        for (Gap gap : gaps) {
            if (!suggestedTopics.add(gap.topic())) {
                continue;
            }
            String action = "回答依据".equals(gap.topic())
                    ? "先用要点写下真实做法（背景-行动-结果），再口述一遍，确保每句话都有依据。"
                    : "岗位要求覆盖".equals(gap.topic())
                            ? "从岗位要求中挑 1–2 个主题，各准备一个真实案例（说明你的职责与结果）。"
                            : "针对该主题补充可引用的具体做法或依据，再重新作答。";
            suggestions.add(new Suggestion(order++, gap.topic(), action,
                    issueReasons.getOrDefault(gap.topic(), gap.reason())));
        }
        if (suggestions.isEmpty()) {
            String topic = jobSkills.isEmpty() ? "综合表达" : jobSkills.get(0);
            suggestions.add(new Suggestion(1, topic,
                    jobSkills.isEmpty()
                            ? "换一组真实回答完成下一轮，保持每个维度都有可引用依据。"
                            : "用 1 分钟口述该岗位要求的真实案例（背景-行动-结果）。",
                    "本场未出现低分或缺口维度，下一轮可继续巩固岗位要求。"));
        }

        List<NextRoundTopic> nextRound = nextRound(jobSkills, blindSpots, gaps);
        String notice = "报告仅基于本场已保存的评价与回答原话：盲区来自实际低分维度，缺口来自拒评/未覆盖维度；"
                + "不计算总分或百分比，不虚构趋势。";
        return new TrainingReportResponse(interviewId, chatTitle(session.getSessionId()), userRole,
                session.getStatus(), byTurn.size(), false, notice, evaluations,
                List.copyOf(blindSpots), List.copyOf(gaps), List.copyOf(suggestions),
                List.copyOf(nextRound));
    }

    private String chatTitle(Long chatSessionId) {
        if (chatSessionId == null) {
            return null;
        }
        try {
            return jdbc.queryForObject("SELECT title FROM chat_session WHERE id = ?",
                    String.class, chatSessionId);
        } catch (RuntimeException error) {
            return null;
        }
    }

    private List<String> jobSkills(Long jobId) {
        if (jobId == null) {
            return List.of();
        }
        return jdbc.queryForList("""
                SELECT skill FROM job_requirement
                WHERE job_id = ? AND confirm_status NOT IN ('REJECTED','DELETED')
                ORDER BY CASE category
                           WHEN 'MUST' THEN 0 WHEN 'NICE' THEN 1 WHEN 'EXPERIENCE' THEN 2
                           WHEN 'DOMAIN' THEN 3 ELSE 4 END, sort_order, id
                """, String.class, jobId).stream()
                .filter(skill -> skill != null && !skill.isBlank())
                .map(String::trim)
                .distinct()
                .toList();
    }

    private static List<NextRoundTopic> nextRound(
            List<String> jobSkills, List<BlindSpot> blindSpots, List<Gap> gaps) {
        List<NextRoundTopic> result = new ArrayList<>();
        Set<String> seen = new LinkedHashSet<>();
        int order = 1;
        for (String skill : jobSkills) {
            if (seen.add(skill) && result.size() < 5) {
                result.add(new NextRoundTopic(order++, skill, "来自当前岗位要求（按 MUST→NICE 等类别与顺序）"));
            }
        }
        for (BlindSpot blindSpot : blindSpots) {
            if (result.size() < 5 && seen.add(blindSpot.topic())) {
                result.add(new NextRoundTopic(order++, blindSpot.topic(),
                        "本场该维度得分较低（" + blindSpot.score() + "/5）：需要针对性练习"));
            }
        }
        for (Gap gap : gaps) {
            if (result.size() < 5 && seen.add(gap.topic())) {
                result.add(new NextRoundTopic(order++, gap.topic(), "本场存在缺口：" + gap.reason()));
            }
        }
        if (result.isEmpty()) {
            result.add(new NextRoundTopic(1, "综合表达", "本场未绑定岗位要求或未发现明显缺口，下一轮可先绑定岗位"));
            result.add(new NextRoundTopic(2, "项目复盘", "用背景-行动-结果练习一个真实项目"));
        }
        return result;
    }

    private static String label(String dimension) {
        return switch (dimension) {
            case "TECH_ACCURACY" -> "技术准确性";
            case "TECH_DEPTH" -> "技术深度";
            case "PROJECT_EXPRESSION" -> "项目表达";
            case "LOGIC" -> "逻辑清晰";
            case "JD_COVERAGE" -> "JD 覆盖";
            default -> dimension;
        };
    }
}
