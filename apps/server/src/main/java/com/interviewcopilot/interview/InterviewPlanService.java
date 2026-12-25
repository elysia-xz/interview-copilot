package com.interviewcopilot.interview;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import org.springframework.stereotype.Service;

import com.interviewcopilot.interview.entity.InterviewSession;
import com.interviewcopilot.job.JobMapper;
import com.interviewcopilot.job.JobService;
import com.interviewcopilot.matching.InterviewFocusService;
import com.interviewcopilot.matching.MatchingFactMapper;
import com.interviewcopilot.matching.MatchingService;

/**
 * 面试计划生成（TASK-082，确定性、不调用模型）。
 *
 * <p>选题顺序：
 * <ol>
 *   <li>同时有简历 + 岗位：复用匹配分析（**只计算不持久化**）的面试重点 focus；
 *       按 focus 的优先级（MUST → NICE → EXPERIENCE → DOMAIN → SOFT，同类别按缺口优先）
 *       取前 `plannedTurns` 题，不机械“每类各一题”；MUST 优先覆盖。</li>
 *   <li>仅有岗位：按岗位要求生成问题（不引用个人经历证据）。</li>
 *   <li>仅有简历：按已确认/可引用的简历事实生成问题。</li>
 *   <li>都没有：通用面试问题。</li>
 * </ol>
 *
 * <p>计划不持久化：题目与顺序由当前数据确定性推导，因此退出后重新进入也能复现；
 * 题目去重，避免重复同题。
 */
@Service
public class InterviewPlanService {

    public static final int DEFAULT_TURNS = 5;
    private static final int MAX_NOTICE_QUESTION_CHARS = 80;
    private static final int MAX_THEME_CHARS = 40;

    private static final List<String> GENERIC_QUESTIONS = List.of(
            "请做一个简短的自我介绍，重点说明与你应聘岗位相关的经历。",
            "请挑选一个你最熟悉的项目，说明你的职责、关键难点和结果。",
            "请说明你在项目中做过的一次技术取舍，以及为什么这样选择。",
            "请谈谈你最近学习的一项技术，以及它解决了什么问题。");

    private final MatchingService matchingService;
    private final JobService jobService;
    private final MatchingFactMapper factMapper;

    public InterviewPlanService(
            MatchingService matchingService,
            JobService jobService,
            MatchingFactMapper factMapper) {
        this.matchingService = matchingService;
        this.jobService = jobService;
        this.factMapper = factMapper;
    }

    /** 按会话绑定的简历/岗位生成计划。 */
    public InterviewPlan build(InterviewSession session) {
        int configured = session.getPlannedTurns() == null
                ? DEFAULT_TURNS
                : Math.max(1, session.getPlannedTurns());
        List<InterviewPlanItem> items = new ArrayList<>();
        Set<String> usedQuestions = new HashSet<>();
        String notice = null;

        if (session.getResumeId() != null && session.getJobId() != null) {
            MatchingService.MatchAnalysis analysis = matchingService.preview(
                    session.getResumeId(), session.getJobId());
            for (InterviewFocusService.FocusItem focus : analysis.focus()) {
                add(items, usedQuestions, configured,
                        focus.requirementId(), focus.category(), focus.skill(), focus.status(),
                        focus.priorityLevel(), focus.theme(), focus.factIds(), focus.suggestedQuestion());
            }
            if (items.isEmpty()) {
                notice = analysis.focusNotice();
                addFactPlan(items, usedQuestions, configured, session.getResumeId());
                if (items.isEmpty()) {
                    addGenericPlan(items, usedQuestions, configured);
                }
                if (notice == null) {
                    notice = "当前岗位没有可用的面试重点，已按简历事实/通用问题生成计划。";
                }
            } else if (items.size() < configured) {
                notice = "可用面试重点共 " + items.size() + " 个，已全部纳入计划。";
            }
        } else if (session.getJobId() != null) {
            JobService.JobDetail job = jobService.get(session.getJobId());
            for (JobMapper.RequirementRow requirement : job.requirements()) {
                if ("REJECTED".equals(requirement.getConfirmStatus())
                        || "DELETED".equals(requirement.getConfirmStatus())) {
                    continue;
                }
                String skill = safeSkill(requirement.getSkill());
                add(items, usedQuestions, configured,
                        requirement.getId(), requirement.getCategory(), skill, null,
                        "MUST".equals(requirement.getCategory()) ? "HIGH" : "MEDIUM",
                        skill, List.of(),
                        "岗位要求「" + skill + "」：请结合真实经历说明你的理解、具体做法与结果；"
                                + "如果没有相关经历，请如实说明你的思路。");
            }
            notice = "未选择简历：面试计划按岗位要求生成，不会引用个人经历证据。";
            if (items.isEmpty()) {
                addGenericPlan(items, usedQuestions, configured);
                notice = "岗位没有可用要求，已生成通用面试问题。";
            }
        } else if (session.getResumeId() != null) {
            addFactPlan(items, usedQuestions, configured, session.getResumeId());
            notice = "未选择岗位：面试计划按简历中的事实生成。";
            if (items.isEmpty()) {
                addGenericPlan(items, usedQuestions, configured);
                notice = "没有可用的简历事实，已生成通用面试问题。";
            }
        } else {
            addGenericPlan(items, usedQuestions, configured);
            notice = "未选择简历或岗位：已生成通用面试问题。";
        }

        return new InterviewPlan(List.copyOf(items), notice);
    }

    private void addFactPlan(
            List<InterviewPlanItem> items, Set<String> usedQuestions, int configured, Long resumeId) {
        if (resumeId == null) {
            return;
        }
        List<MatchingFactMapper.FactSignal> signals = new ArrayList<>(factMapper.listSignals(resumeId));
        signals.sort(Comparator
                .comparingInt((MatchingFactMapper.FactSignal signal) -> factCategoryRank(signal.category()))
                .thenComparingLong(MatchingFactMapper.FactSignal::id));
        for (MatchingFactMapper.FactSignal signal : signals) {
            if (!eligibleFact(signal)) {
                continue;
            }
            String content = signal.content() == null ? "" : signal.content().trim();
            if (content.isEmpty()) {
                continue;
            }
            String question = "你简历中提到：「" + truncate(content, MAX_NOTICE_QUESTION_CHARS)
                    + "」。请具体说明这件事的背景、你的职责、做法与结果。";
            add(items, usedQuestions, configured,
                    null, signal.category(), firstTechTerm(signal.techTerms()), "FACT",
                    "MEDIUM", truncate(content, MAX_THEME_CHARS),
                    List.of(signal.id()), question);
        }
    }

    private void addGenericPlan(List<InterviewPlanItem> items, Set<String> usedQuestions, int configured) {
        for (String question : GENERIC_QUESTIONS) {
            add(items, usedQuestions, configured,
                    null, "GENERAL", "综合能力", "GENERAL", "LOW", "综合", List.of(), question);
        }
    }

    private void add(
            List<InterviewPlanItem> items,
            Set<String> usedQuestions,
            int configured,
            Long requirementId,
            String category,
            String skill,
            String status,
            String priorityLevel,
            String theme,
            List<Long> factIds,
            String question) {
        if (items.size() >= configured) {
            return;
        }
        String text = question == null ? "" : question.trim();
        if (text.isEmpty() || !usedQuestions.add(text)) {
            return;
        }
        items.add(new InterviewPlanItem(
                items.size() + 1,
                requirementId,
                category,
                skill,
                status,
                priorityLevel,
                theme,
                factIds == null ? List.of() : List.copyOf(factIds),
                text));
    }

    private static boolean eligibleFact(MatchingFactMapper.FactSignal signal) {
        if (signal == null || "REJECTED".equals(signal.confirmStatus())
                || "DELETED".equals(signal.confirmStatus())) {
            return false;
        }
        if ("CONFIRMED".equals(signal.confirmStatus())) {
            return true;
        }
        return "PENDING".equals(signal.confirmStatus())
                && "RESUME_EXTRACTED".equals(signal.sourceType());
    }

    private static int factCategoryRank(String category) {
        if (category == null) {
            return 7;
        }
        return switch (category) {
            case "RESPONSIBILITY" -> 0;
            case "TECH_USAGE" -> 1;
            case "DIFFICULTY" -> 2;
            case "SOLUTION" -> 3;
            case "RESULT" -> 4;
            case "METRIC" -> 5;
            default -> 6;
        };
    }

    private static String firstTechTerm(String techTerms) {
        if (techTerms == null || techTerms.isBlank()) {
            return "项目经历";
        }
        for (String part : techTerms.split("[,，、;；\\s]+")) {
            String value = part.trim();
            if (!value.isEmpty()) {
                return value;
            }
        }
        return "项目经历";
    }

    private static String safeSkill(String skill) {
        String value = skill == null ? "" : skill.trim();
        return value.isEmpty() ? "该要求" : value;
    }

    private static String truncate(String value, int max) {
        if (value == null) {
            return "";
        }
        String text = value.trim();
        return text.length() <= max ? text : text.substring(0, max) + "…";
    }
}
