package com.interviewcopilot.interview;

import java.util.List;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.interviewcopilot.chat.SessionService;
import com.interviewcopilot.chat.dto.SessionCreateRequest;
import com.interviewcopilot.chat.dto.SessionResponse;
import com.interviewcopilot.chat.repository.ChatSessionMapper;
import com.interviewcopilot.common.error.BusinessException;
import com.interviewcopilot.common.error.ErrorCode;
import com.interviewcopilot.evidence.AnswerMode;
import com.interviewcopilot.interview.dto.InterviewFinishResponse;
import com.interviewcopilot.interview.dto.InterviewSessionCreateRequest;
import com.interviewcopilot.interview.dto.InterviewSessionResponse;
import com.interviewcopilot.interview.dto.RoleLabels;
import com.interviewcopilot.interview.entity.InterviewSession;
import com.interviewcopilot.interview.repository.InterviewSessionMapper;

/**
 * 面试会话与角色模型（TASK-081 / ADR-024 / ADR-026）。
 *
 * <p>一场面试 = 一条 `chat_session`（`scene` 按 mode 映射）+ 一条 `interview_session`
 * （`session_id UNIQUE` 天然 1:1）。本服务只负责创建与结束：
 * <ul>
 *   <li>创建：校验角色/扮演对象/留存/模式，建立 1:1 绑定并写入 V7 角色列；</li>
 *   <li>结束：SAVE 保留消息并置 FINISHED；DISCARD 物理删除 chat_session（级联消息与
 *       interview_session 行），数据库不留残留。</li>
 * </ul>
 *
 * <p>删除 `chat_session` 会自动级联删除 `interview_session`（外键 ON DELETE CASCADE）；
 * 删除简历/岗位由 V3 外键 `SET NULL`，不删除面试记录。
 */
@Service
public class InterviewSessionService {

    private static final Logger log = LoggerFactory.getLogger(InterviewSessionService.class);

    static final String DEFAULT_TITLE = "模拟面试";
    static final String STATUS_ACTIVE = "ACTIVE";
    static final String STATUS_FINISHED = "FINISHED";

    private final InterviewSessionMapper interviewMapper;
    private final ChatSessionMapper chatSessionMapper;
    private final SessionService sessionService;
    private final JdbcTemplate jdbc;

    public InterviewSessionService(
            InterviewSessionMapper interviewMapper,
            ChatSessionMapper chatSessionMapper,
            SessionService sessionService,
            JdbcTemplate jdbc) {
        this.interviewMapper = interviewMapper;
        this.chatSessionMapper = chatSessionMapper;
        this.sessionService = sessionService;
        this.jdbc = jdbc;
    }

    /** 创建面试会话（chat_session + interview_session，单事务）。 */
    @Transactional
    public InterviewSessionResponse create(InterviewSessionCreateRequest request) {
        InterviewSessionCreateRequest safe = request == null
                ? new InterviewSessionCreateRequest(
                        null, null, null, null, null, null, null, null, null, null, null, null)
                : request;

        String title = safe.title() == null || safe.title().isBlank()
                ? DEFAULT_TITLE
                : safe.title().trim();
        if (title.length() > 100) {
            throw validation("title", "title 长度不能超过 100");
        }

        InterviewMode mode = parseMode(safe.mode());
        UserRole userRole = parseUserRole(safe.userRole());
        AiPersona aiPersona = parseAiPersona(safe.aiPersona());
        TranscriptRetention retention = parseRetention(safe.transcriptRetention());
        boolean voiceEnabled = Boolean.TRUE.equals(safe.voiceEnabled());
        Long sttProviderId = safe.sttProviderId();
        if (sttProviderId != null) {
            // V8（TASK-084）后 stt_provider 表已存在：校验引用存在，避免悬空外键/500
            Integer providerCount = jdbc.queryForObject(
                    "SELECT COUNT(*) FROM stt_provider WHERE id = ?", Integer.class, sttProviderId);
            if (providerCount == null || providerCount == 0) {
                throw new BusinessException(ErrorCode.COMMON_NOT_FOUND, "STT 供应商不存在");
            }
        }
        String answerMode = parseAnswerMode(safe.answerMode());
        InterviewDifficulty difficulty = parseDifficulty(safe.difficulty());
        if (safe.plannedTurns() != null && (safe.plannedTurns() < 1 || safe.plannedTurns() > 100)) {
            throw validation("plannedTurns", "plannedTurns 须在 1 到 100 之间");
        }
        validateResume(safe.resumeId());
        validateJob(safe.jobId());

        // 场景与默认提示词：候选人模拟面试使用 MOCK_INTERVIEWER；其他情况用 QA_DEFAULT
        String promptCode = mode == InterviewMode.MOCK_INTERVIEW && userRole == UserRole.CANDIDATE
                ? "MOCK_INTERVIEWER"
                : "QA_DEFAULT";
        SessionResponse chat = sessionService.create(new SessionCreateRequest(
                title, mode.chatScene(), null, null, promptCode));

        InterviewSession row = new InterviewSession();
        row.setSessionId(chat.id());
        row.setResumeId(safe.resumeId());
        row.setJobId(safe.jobId());
        row.setMode(mode.name());
        row.setAnswerMode(answerMode);
        row.setDifficulty(difficulty == null ? null : difficulty.name());
        row.setPlannedTurns(safe.plannedTurns());
        row.setStatus(STATUS_ACTIVE);
        row.setUserRole(userRole.name());
        row.setAiPersona(aiPersona.name());
        row.setTranscriptRetention(retention.name());
        row.setVoiceEnabled(voiceEnabled ? 1 : 0);
        row.setSttProviderId(sttProviderId);
        interviewMapper.insert(row);

        InterviewSession saved = interviewMapper.findById(row.getId());
        log.info("interview session created (mode={}, userRole={}, retention={}, voiceEnabled={})",
                mode, userRole, retention, voiceEnabled);
        return toResponse(saved, chat);
    }

    /** 会话详情（TASK-083 工作台恢复用；含角色标签、留存策略与上下文绑定）。 */
    public InterviewSessionResponse get(long id) {
        if (id <= 0) {
            throw validation("id", "id 须为正整数");
        }
        InterviewSession row = interviewMapper.findById(id);
        if (row == null) {
            throw new BusinessException(ErrorCode.COMMON_NOT_FOUND, "面试会话不存在");
        }
        SessionResponse chat = sessionService.get(row.getSessionId());
        return toResponse(row, chat);
    }

    /** 结束面试：SAVE 留存；DISCARD 物理删除会话与消息。 */
    @Transactional
    public InterviewFinishResponse finish(long id) {
        if (id <= 0) {
            throw validation("id", "id 须为正整数");
        }
        InterviewSession session = interviewMapper.findById(id);
        if (session == null) {
            throw new BusinessException(ErrorCode.COMMON_NOT_FOUND, "面试会话不存在");
        }
        if (!STATUS_ACTIVE.equals(session.getStatus())) {
            throw new BusinessException(ErrorCode.INTERVIEW_SESSION_CLOSED, "面试会话已结束");
        }
        int updated = interviewMapper.finishActive(id);
        if (updated == 0) {
            // 并发结束：另一请求已先结束
            throw new BusinessException(ErrorCode.INTERVIEW_SESSION_CLOSED, "面试会话已结束");
        }
        InterviewSession finished = interviewMapper.findById(id);
        String retention = session.getTranscriptRetention() == null
                ? TranscriptRetention.DISCARD.name()
                : session.getTranscriptRetention();
        boolean discard = !TranscriptRetention.SAVE.name().equals(retention);
        boolean transcriptDeleted = false;
        if (discard) {
            // 外键 ON DELETE CASCADE：chat_message / answer_evidence / interview_session 一并删除
            chatSessionMapper.deleteById(session.getSessionId());
            transcriptDeleted = true;
        }
        log.info("interview session finished (retention={}, transcriptDeleted={})",
                retention, transcriptDeleted);
        return new InterviewFinishResponse(
                id,
                session.getSessionId(),
                STATUS_FINISHED,
                retention,
                transcriptDeleted,
                finished == null ? null : finished.getEndedAt());
    }

    // ------------------------------------------------------------------

    private static InterviewSessionResponse toResponse(InterviewSession row, SessionResponse chat) {
        UserRole role = UserRole.parse(row.getUserRole());
        RoleLabels labels = new RoleLabels(role.userLabel(), role.assistantLabel());
        return new InterviewSessionResponse(
                row.getId(),
                row.getSessionId(),
                chat == null ? null : chat.title(),
                chat == null ? null : chat.scene(),
                chat == null ? null : chat.promptCode(),
                row.getMode(),
                row.getUserRole(),
                row.getAiPersona(),
                labels,
                row.getTranscriptRetention(),
                row.getVoiceEnabled() != null && row.getVoiceEnabled() == 1,
                row.getSttProviderId(),
                row.getResumeId(),
                row.getJobId(),
                row.getAnswerMode(),
                row.getDifficulty(),
                row.getPlannedTurns(),
                row.getStatus(),
                row.getStartedAt(),
                row.getEndedAt());
    }

    private void validateResume(Long resumeId) {
        if (resumeId == null) {
            return;
        }
        Integer count = jdbc.queryForObject(
                "SELECT COUNT(*) FROM resume_document WHERE id = ?", Integer.class, resumeId);
        if (count == null || count == 0) {
            throw new BusinessException(ErrorCode.PROFILE_RESUME_NOT_FOUND, "简历不存在或已被删除");
        }
    }

    private void validateJob(Long jobId) {
        if (jobId == null) {
            return;
        }
        Integer count = jdbc.queryForObject(
                "SELECT COUNT(*) FROM job_profile WHERE id = ?", Integer.class, jobId);
        if (count == null || count == 0) {
            throw new BusinessException(ErrorCode.JOB_NOT_FOUND, "岗位不存在或已被删除");
        }
    }

    private static InterviewMode parseMode(String raw) {
        try {
            return InterviewMode.parse(raw);
        } catch (IllegalArgumentException error) {
            throw validation("mode", error.getMessage());
        }
    }

    private static UserRole parseUserRole(String raw) {
        try {
            return UserRole.parse(raw);
        } catch (IllegalArgumentException error) {
            throw validation("userRole", error.getMessage());
        }
    }

    private static AiPersona parseAiPersona(String raw) {
        try {
            return AiPersona.parse(raw);
        } catch (IllegalArgumentException error) {
            throw validation("aiPersona", error.getMessage());
        }
    }

    private static TranscriptRetention parseRetention(String raw) {
        try {
            return TranscriptRetention.parse(raw);
        } catch (IllegalArgumentException error) {
            throw validation("transcriptRetention", error.getMessage());
        }
    }

    private static InterviewDifficulty parseDifficulty(String raw) {
        try {
            return InterviewDifficulty.parse(raw);
        } catch (IllegalArgumentException error) {
            throw validation("difficulty", error.getMessage());
        }
    }

    private static String parseAnswerMode(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            return AnswerMode.parse(raw).name();
        } catch (IllegalArgumentException error) {
            throw validation("answerMode", "answerMode 须为 CONCISE、STANDARD、DEEP、STAR 或 PRINCIPLE");
        }
    }

    private static BusinessException validation(String field, String message) {
        return new BusinessException(ErrorCode.COMMON_VALIDATION_FAILED, "参数校验失败",
                Map.of("fields", List.of(Map.of("field", field, "message", message))));
    }
}
