package com.interviewcopilot.interview;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.interviewcopilot.chat.MessageService;
import com.interviewcopilot.chat.dto.MessageResponse;
import com.interviewcopilot.common.error.BusinessException;
import com.interviewcopilot.common.error.ErrorCode;
import com.interviewcopilot.evidence.AnswerFactMapper;
import com.interviewcopilot.evidence.AnswerFactRow;
import com.interviewcopilot.interview.dto.AnswerAnalysis;
import com.interviewcopilot.interview.dto.InterviewAnswerResponse;
import com.interviewcopilot.interview.dto.InterviewNextResponse;
import com.interviewcopilot.interview.dto.InterviewPlanItemView;
import com.interviewcopilot.interview.dto.InterviewPlanView;
import com.interviewcopilot.interview.entity.InterviewSession;
import com.interviewcopilot.interview.repository.InterviewSessionMapper;

/**
 * 模拟面试对话引擎（TASK-082 / ADR-024）。
 *
 * <p>AI 面试官（`user_role=CANDIDATE`）的计划、提问与动态追问：
 * <ul>
 *   <li>{@link #next(long)}：返回当前未回答的问题；若上一条回答已提交，则按四维判定决定
 *       追问/纠偏（同一主问题 ≤3 次）或推进到下一道主问题；计划耗尽时返回 {@code FINISHED}。
 *       问题/追问作为 `assistant` 消息写入 `chat_message`。</li>
 *   <li>{@link #submitAnswer(long, String)}：写入候选人回答（`user` 消息），返回四维判定；
 *       不直接写追问（由随后的 {@code /next} 生成）。</li>
 * </ul>
 *
 * <p>**状态不落额外表**：计划由当前简历/岗位确定性生成；进度从已完成的 `chat_message`
 * 序列推导（主问题文本与计划比对、其余 assistant 消息视为追问），因此重启/退出后可恢复。
 * 不调用模型、不输出百分比；所有追问/纠偏只引用已确认事实或要求候选人补充，不替候选人编造经历。
 */
@Service
public class InterviewDialogService {

    private static final Logger log = LoggerFactory.getLogger(InterviewDialogService.class);

    public static final int FOLLOW_UP_LIMIT = 3;
    public static final String KIND_QUESTION = "QUESTION";
    public static final String KIND_FOLLOW_UP = "FOLLOW_UP";
    public static final String KIND_CORRECTION = "CORRECTION";
    public static final String KIND_FINISHED = "FINISHED";

    private final InterviewSessionMapper sessionMapper;
    private final InterviewPlanService planService;
    private final InterviewAnswerAnalyzer analyzer;
    private final MessageService messageService;
    private final AnswerFactMapper factMapper;

    public InterviewDialogService(
            InterviewSessionMapper sessionMapper,
            InterviewPlanService planService,
            InterviewAnswerAnalyzer analyzer,
            MessageService messageService,
            AnswerFactMapper factMapper) {
        this.sessionMapper = sessionMapper;
        this.planService = planService;
        this.analyzer = analyzer;
        this.messageService = messageService;
        this.factMapper = factMapper;
    }

    /** 获取当前/下一道问题（含追问判定）；幂等：已有未回答问题时不重复提问。 */
    @Transactional
    public InterviewNextResponse next(long id) {
        InterviewSession session = requireActiveCandidate(id);
        InterviewPlan plan = planService.build(session);
        List<MessageResponse> messages = completedMessages(session);
        ConversationState state = deriveState(messages, plan);
        Set<String> existing = existingAssistantContents(messages);

        if (plan.items().isEmpty()) {
            return finished(plan, session, state, "当前没有可用的面试题，请补充简历或岗位要求后再开始。");
        }

        if (state.pending()) {
            InterviewPlanItem topic = topicAt(plan, state.mainAsked());
            String kind = state.followUpCount() == 0 ? KIND_QUESTION : pendingFollowUpKind(topic, state);
            return new InterviewNextResponse(
                    kind, state.pendingQuestion(), state.mainAsked(), state.followUpCount(),
                    FOLLOW_UP_LIMIT, false, view(topic, true),
                    planView(plan, session, state.mainAsked()), null, plan.notice());
        }

        if (state.mainAsked() == 0) {
            InterviewPlanItem first = plan.items().get(0);
            String question = uniqueQuestion(first.question(), existing, first.turnNo());
            appendAssistant(session, question);
            return new InterviewNextResponse(
                    KIND_QUESTION, question, 1, 0, FOLLOW_UP_LIMIT, false,
                    view(first, true), planView(plan, session, 1), null, plan.notice());
        }

        InterviewPlanItem current = topicAt(plan, state.mainAsked());
        String lastAnswer = state.lastUserAnswer();
        if (state.followUpCount() < FOLLOW_UP_LIMIT) {
            List<AnswerFactRow> facts = loadFacts(current);
            AnswerAnalysis analysis = analyzer.analyze(current, lastAnswer, facts);
            if (!InterviewAnswerAnalyzer.VERDICT_CLEAR.equals(analysis.verdict())) {
                int followUpNo = state.followUpCount() + 1;
                String factContent = firstConfirmedContent(facts);
                String followUp = analyzer.followUpText(current, analysis, followUpNo, factContent);
                String question = uniqueQuestion(followUp, existing, state.mainAsked());
                appendAssistant(session, question);
                String kind = InterviewAnswerAnalyzer.VERDICT_WRONG.equals(analysis.verdict())
                        ? KIND_CORRECTION
                        : KIND_FOLLOW_UP;
                return new InterviewNextResponse(
                        kind, question, state.mainAsked(), followUpNo, FOLLOW_UP_LIMIT, false,
                        view(current, true), planView(plan, session, state.mainAsked()),
                        analysis, plan.notice());
            }
        }

        // 回答清晰，或同一主问题追问已达上限 → 推进下一道主问题
        if (state.mainAsked() >= plan.items().size()) {
            return finished(plan, session, state, "面试题目已全部完成，请结束面试。");
        }
        InterviewPlanItem next = plan.items().get(state.mainAsked());
        String question = uniqueQuestion(next.question(), existing, next.turnNo());
        appendAssistant(session, question);
        return new InterviewNextResponse(
                KIND_QUESTION, question, state.mainAsked() + 1, 0, FOLLOW_UP_LIMIT, false,
                view(next, true), planView(plan, session, state.mainAsked() + 1), null, plan.notice());
    }

    /** 提交候选人回答；只写 user 消息并返回判定，下一题/追问由 /next 生成。 */
    @Transactional
    public InterviewAnswerResponse submitAnswer(long id, String answer) {
        InterviewSession session = requireActiveCandidate(id);
        String trimmed = answer == null ? "" : answer.trim();
        if (trimmed.isEmpty()) {
            throw validation("answer", "answer 不能为空");
        }
        InterviewPlan plan = planService.build(session);
        List<MessageResponse> messages = completedMessages(session);
        ConversationState state = deriveState(messages, plan);

        if (plan.items().isEmpty()) {
            throw validation("answer", "当前没有可用的面试题，请补充简历或岗位后再开始");
        }
        if (!state.pending() || state.mainAsked() == 0) {
            throw validation("answer", "当前没有待回答的问题，请先调用 /next 获取下一题");
        }

        InterviewPlanItem topic = topicAt(plan, state.mainAsked());
        AnswerAnalysis analysis = analyzer.analyze(topic, trimmed, loadFacts(topic));
        messageService.append(session.getSessionId(), "user", trimmed, "COMPLETED");
        boolean followUpExpected = !InterviewAnswerAnalyzer.VERDICT_CLEAR.equals(analysis.verdict())
                && state.followUpCount() < FOLLOW_UP_LIMIT;
        log.info("interview answer submitted (turn={}, followUpNo={}, verdict={})",
                state.mainAsked(), state.followUpCount(), analysis.verdict());
        return new InterviewAnswerResponse(
                state.mainAsked(), state.followUpCount(), analysis, followUpExpected,
                FOLLOW_UP_LIMIT, plan.notice());
    }

    // ------------------------------------------------------------------

    private InterviewSession requireActiveCandidate(long id) {
        if (id <= 0) {
            throw validation("id", "id 须为正整数");
        }
        InterviewSession session = sessionMapper.findById(id);
        if (session == null) {
            throw new BusinessException(ErrorCode.COMMON_NOT_FOUND, "面试会话不存在");
        }
        if (!"ACTIVE".equals(session.getStatus())) {
            throw new BusinessException(ErrorCode.INTERVIEW_SESSION_CLOSED, "面试会话已结束");
        }
        if (!"CANDIDATE".equals(session.getUserRole())) {
            throw validation("userRole", "该接口仅用于候选人模拟面试（AI 面试官）");
        }
        return session;
    }

    private List<MessageResponse> completedMessages(InterviewSession session) {
        List<MessageResponse> all = messageService.list(session.getSessionId(), null);
        List<MessageResponse> completed = new ArrayList<>();
        for (MessageResponse message : all) {
            if (message == null) {
                continue;
            }
            if (!"COMPLETED".equals(message.status())) {
                continue;
            }
            if ("user".equals(message.role()) || "assistant".equals(message.role())) {
                completed.add(message);
            }
        }
        completed.sort(Comparator.comparingInt(MessageResponse::seq));
        return completed;
    }

    /**
     * 从消息序列推导会话进度：主问题按计划文本匹配；其余 assistant 消息计为追问。
     */
    private ConversationState deriveState(List<MessageResponse> messages, InterviewPlan plan) {
        int mainAsked = 0;
        int followUpCount = 0;
        boolean pending = false;
        String pendingQuestion = null;
        String lastUserAnswer = null;
        String answerBeforePending = null;

        for (MessageResponse message : messages) {
            if ("assistant".equals(message.role())) {
                if (mainAsked < plan.items().size()
                        && plan.items().get(mainAsked).question().equals(message.content())) {
                    mainAsked++;
                    followUpCount = 0;
                    pending = true;
                    pendingQuestion = message.content();
                    answerBeforePending = null;
                } else if (mainAsked > 0) {
                    followUpCount++;
                    pending = true;
                    pendingQuestion = message.content();
                    answerBeforePending = lastUserAnswer;
                }
                // mainAsked == 0 且非计划文本：不计入面试流程（例如历史问答消息）
            } else {
                if (pending) {
                    pending = false;
                    pendingQuestion = null;
                }
                lastUserAnswer = message.content();
            }
        }
        return new ConversationState(
                mainAsked, followUpCount, pending, pendingQuestion, lastUserAnswer, answerBeforePending);
    }

    private String pendingFollowUpKind(InterviewPlanItem topic, ConversationState state) {
        String answerBeforePending = state.answerBeforePending();
        if (answerBeforePending == null || answerBeforePending.isBlank()) {
            return KIND_FOLLOW_UP;
        }
        AnswerAnalysis previous = analyzer.analyze(topic, answerBeforePending, loadFacts(topic));
        return InterviewAnswerAnalyzer.VERDICT_WRONG.equals(previous.verdict())
                ? KIND_CORRECTION
                : KIND_FOLLOW_UP;
    }

    private InterviewPlanItem topicAt(InterviewPlan plan, int mainAsked) {
        int index = Math.max(0, Math.min(plan.items().size() - 1, mainAsked - 1));
        return plan.items().get(index);
    }

    private List<AnswerFactRow> loadFacts(InterviewPlanItem topic) {
        List<AnswerFactRow> facts = new ArrayList<>();
        if (topic == null || topic.factIds() == null) {
            return facts;
        }
        for (Long factId : topic.factIds()) {
            if (factId == null) {
                continue;
            }
            AnswerFactRow row = factMapper.findById(factId);
            if (row != null) {
                facts.add(row);
            }
        }
        return facts;
    }

    private static String firstConfirmedContent(List<AnswerFactRow> facts) {
        for (AnswerFactRow fact : facts) {
            if (fact == null) {
                continue;
            }
            if ("CONFIRMED".equals(fact.confirmStatus())
                    && !"AI_INFERRED".equals(fact.sourceType())
                    && !"GENERAL_KNOWLEDGE".equals(fact.sourceType())
                    && fact.content() != null && !fact.content().isBlank()) {
                return fact.content();
            }
        }
        return null;
    }

    private void appendAssistant(InterviewSession session, String question) {
        messageService.append(session.getSessionId(), "assistant", question, "COMPLETED");
    }

    private static Set<String> existingAssistantContents(List<MessageResponse> messages) {
        Set<String> contents = new HashSet<>();
        for (MessageResponse message : messages) {
            if ("assistant".equals(message.role()) && message.content() != null) {
                contents.add(message.content());
            }
        }
        return contents;
    }

    /** 避免重复同题：若文本已出现，追加题号区分（确定性，不改变题意）。 */
    private static String uniqueQuestion(String text, Set<String> existing, int turnNo) {
        String question = text == null ? "" : text.trim();
        if (!existing.contains(question)) {
            return question;
        }
        String withTurn = question + "（第" + turnNo + "题）";
        if (!existing.contains(withTurn)) {
            return withTurn;
        }
        int attempt = 2;
        while (true) {
            String candidate = question + "（第" + turnNo + "题-" + attempt + "）";
            if (!existing.contains(candidate)) {
                return candidate;
            }
            attempt++;
        }
    }

    private InterviewPlanItemView view(InterviewPlanItem item, boolean asked) {
        return new InterviewPlanItemView(
                item.turnNo(),
                item.requirementId(),
                item.category(),
                item.skill(),
                item.status(),
                item.priorityLevel(),
                item.theme(),
                item.factIds(),
                item.question(),
                asked);
    }

    private InterviewPlanView planView(InterviewPlan plan, InterviewSession session, int askedUpTo) {
        int configured = session.getPlannedTurns() == null
                ? InterviewPlanService.DEFAULT_TURNS
                : Math.max(1, session.getPlannedTurns());
        List<InterviewPlanItemView> items = plan.items().stream()
                .map(item -> view(item, item.turnNo() <= askedUpTo))
                .toList();
        return new InterviewPlanView(configured, plan.items().size(), items, plan.notice());
    }

    private InterviewNextResponse finished(
            InterviewPlan plan, InterviewSession session, ConversationState state, String notice) {
        return new InterviewNextResponse(
                KIND_FINISHED, null, state.mainAsked(), 0, FOLLOW_UP_LIMIT, true, null,
                planView(plan, session, state.mainAsked()), null, notice);
    }

    private static BusinessException validation(String field, String message) {
        return new BusinessException(ErrorCode.COMMON_VALIDATION_FAILED, "参数校验失败",
                Map.of("fields", List.of(Map.of("field", field, "message", message))));
    }

    private record ConversationState(
            int mainAsked,
            int followUpCount,
            boolean pending,
            String pendingQuestion,
            String lastUserAnswer,
            String answerBeforePending) {
    }
}
