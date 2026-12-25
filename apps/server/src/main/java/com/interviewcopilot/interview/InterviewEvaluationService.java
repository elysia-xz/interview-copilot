package com.interviewcopilot.interview;

import java.sql.PreparedStatement;
import java.sql.Statement;
import java.sql.Types;
import java.util.ArrayList;
import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import com.interviewcopilot.chat.MessageService;
import com.interviewcopilot.chat.dto.MessageResponse;
import com.interviewcopilot.common.error.BusinessException;
import com.interviewcopilot.common.error.ErrorCode;
import com.interviewcopilot.interview.dto.EvaluationDimensionResult;
import com.interviewcopilot.interview.dto.InterviewEvaluationResponse;
import com.interviewcopilot.interview.entity.InterviewSession;
import com.interviewcopilot.interview.repository.InterviewSessionMapper;

/**
 * 双角色证据化评价（TASK-088 / ADR-024 / D5）。
 *
 * <p>被评价的“候选人式回答”由 `user_role` 决定：CANDIDATE → 用户自己的回答（`chat_message.role='user'`）；
 * INTERVIEWER → AI 扮演本人所作的回答（`chat_message.role='assistant'`）。评价响应与落库都带
 * `user_role` 快照，避免两角色语义颠倒。**不调用模型、不输出总分/百分比**；
 * 每个有分数的维度都必须带逐字来自回答的原话 `quote`，无依据的维度 `score=null`（拒评）。
 */
@Service
public class InterviewEvaluationService {

    private static final Logger log = LoggerFactory.getLogger(InterviewEvaluationService.class);

    private final InterviewSessionMapper interviewMapper;
    private final MessageService messageService;
    private final AnswerEvaluationEngine engine;
    private final JdbcTemplate jdbc;
    private final TransactionTemplate transactionTemplate;

    public InterviewEvaluationService(
            InterviewSessionMapper interviewMapper,
            MessageService messageService,
            AnswerEvaluationEngine engine,
            JdbcTemplate jdbc,
            TransactionTemplate transactionTemplate) {
        this.interviewMapper = interviewMapper;
        this.messageService = messageService;
        this.engine = engine;
        this.jdbc = jdbc;
        this.transactionTemplate = transactionTemplate;
    }

    /** 评价最近的“候选人式回答”，并把五维度结果写入 `interview_evaluation`（同题替换）。 */
    public InterviewEvaluationResponse evaluateLatest(long interviewId) {
        InterviewSession session = interviewMapper.findById(interviewId);
        if (session == null) {
            throw new BusinessException(ErrorCode.COMMON_NOT_FOUND, "面试会话不存在");
        }
        String userRole = session.getUserRole() == null ? "CANDIDATE" : session.getUserRole();
        String evaluatedRole = "INTERVIEWER".equals(userRole) ? "assistant" : "user";
        String speaker = "INTERVIEWER".equals(userRole) ? "AI（模拟我）" : "我（候选人）";

        List<MessageResponse> messages = messageService.list(session.getSessionId(), null);
        List<MessageResponse> eligible = new ArrayList<>();
        for (MessageResponse message : messages) {
            if (message != null && "COMPLETED".equals(message.status())
                    && evaluatedRole.equals(message.role())
                    && message.content() != null && !message.content().isBlank()) {
                eligible.add(message);
            }
        }
        if (eligible.isEmpty()) {
            throw new BusinessException(ErrorCode.COMMON_VALIDATION_FAILED,
                    "还没有可评价的候选人回答");
        }
        MessageResponse latest = eligible.get(eligible.size() - 1);
        int turnNo = eligible.size();

        List<String> skills = new ArrayList<>();
        if (session.getJobId() != null) {
            skills = jdbc.queryForList("""
                    SELECT skill FROM job_requirement
                    WHERE job_id = ? AND confirm_status NOT IN ('REJECTED','DELETED')
                    """, String.class, session.getJobId());
        }
        AnswerEvaluationEngine.EngineResult result = engine.evaluate(latest.content(), skills);

        final String roleSnapshot = userRole;
        final int finalTurnNo = turnNo;
        transactionTemplate.executeWithoutResult(status -> {
            jdbc.update("DELETE FROM interview_evaluation WHERE interview_id = ? AND turn_no = ?",
                    interviewId, finalTurnNo);
            for (EvaluationDimensionResult dimension : result.dimensions()) {
                insert(interviewId, finalTurnNo, roleSnapshot, dimension);
            }
        });

        String notice = result.refused()
                ? "回答缺少可引用依据，未给出任何分数（拒评）；可补充具体做法后再评价。"
                : "每个分数均引用被评价回答的原话；不计算总分或百分比。";
        log.info("interview evaluated (userRole={}, turnNo={}, scoredDimensions={}, refused={})",
                userRole, turnNo,
                result.dimensions().stream().filter(d -> d.score() != null).count(), result.refused());
        return new InterviewEvaluationResponse(
                interviewId, userRole, evaluatedRole, speaker, turnNo,
                result.dimensions(), result.refused(), notice);
    }

    private void insert(long interviewId, int turnNo, String userRole, EvaluationDimensionResult dimension) {
        KeyHolder keyHolder = new GeneratedKeyHolder();
        jdbc.update(connection -> {
            PreparedStatement statement = connection.prepareStatement("""
                    INSERT INTO interview_evaluation
                        (interview_id, turn_no, dimension, score, rationale, quote, user_role)
                    VALUES (?, ?, ?, ?, ?, ?, ?)
                    """, Statement.RETURN_GENERATED_KEYS);
            statement.setLong(1, interviewId);
            statement.setInt(2, turnNo);
            statement.setString(3, dimension.dimension());
            if (dimension.score() == null) {
                statement.setNull(4, Types.INTEGER);
            } else {
                statement.setInt(4, dimension.score());
            }
            statement.setString(5, dimension.rationale());
            if (dimension.quote() == null) {
                statement.setNull(6, Types.VARCHAR);
            } else {
                statement.setString(6, dimension.quote());
            }
            statement.setString(7, userRole);
            return statement;
        }, keyHolder);
    }
}
