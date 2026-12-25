package com.interviewcopilot.evidence;

import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import com.interviewcopilot.chat.repository.ChatMessageMapper;
import com.interviewcopilot.common.error.BusinessException;
import com.interviewcopilot.common.error.ErrorCode;

/**
 * 事实核查编排（TASK-078）。
 *
 * <p>流程：解析结构化回答 → 读取 claim 引用的事实行 → 执行 C1–C5 核验 → 在短事务内
 * 将核验记录写入 `answer_evidence`。不调用模型；不修改用户事实；不读取简历全文。
 */
@Service
public class AnswerVerificationService {

    private static final Logger log = LoggerFactory.getLogger(AnswerVerificationService.class);

    private final AnswerPayloadParser parser;
    private final AnswerVerifier verifier;
    private final AnswerFactMapper factMapper;
    private final AnswerEvidenceWriter writer;
    private final ChatMessageMapper messageMapper;

    public AnswerVerificationService(
            AnswerPayloadParser parser,
            AnswerVerifier verifier,
            AnswerFactMapper factMapper,
            AnswerEvidenceWriter writer,
            ChatMessageMapper messageMapper) {
        this.parser = parser;
        this.verifier = verifier;
        this.factMapper = factMapper;
        this.writer = writer;
        this.messageMapper = messageMapper;
    }

    /** 解析并核验；不落库（便于草稿/测试）。默认 STANDARD 模式。 */
    public AnswerVerification verifyRaw(String rawJson, long resumeId) {
        return verifyRaw(rawJson, resumeId, AnswerMode.STANDARD);
    }

    /** 解析并核验（指定回答模式）；不落库。 */
    public AnswerVerification verifyRaw(String rawJson, long resumeId, AnswerMode mode) {
        return verify(parser.parse(rawJson), resumeId, mode);
    }

    /** 核验已解析的结构化回答；不落库。默认 STANDARD 模式。 */
    public AnswerVerification verify(AnswerPayload payload, long resumeId) {
        return verify(payload, resumeId, AnswerMode.STANDARD);
    }

    /** 核验已解析的结构化回答（指定回答模式）；不落库。 */
    public AnswerVerification verify(AnswerPayload payload, long resumeId, AnswerMode mode) {
        return verifier.verify(payload, resumeId, loadFacts(payload), mode);
    }

    /** 解析、核验并落库到指定 assistant 消息。默认 STANDARD 模式。 */
    public AnswerVerification verifyAndPersist(String rawJson, long resumeId, long assistantMessageId) {
        return verifyAndPersist(rawJson, resumeId, assistantMessageId, AnswerMode.STANDARD);
    }

    /** 解析、核验并落库（指定回答模式）。 */
    public AnswerVerification verifyAndPersist(
            String rawJson, long resumeId, long assistantMessageId, AnswerMode mode) {
        if (messageMapper.findById(assistantMessageId) == null) {
            throw new BusinessException(ErrorCode.COMMON_NOT_FOUND, "待核查的助手消息不存在");
        }
        AnswerVerification verification = verifyRaw(rawJson, resumeId, mode);
        writer.replace(assistantMessageId, verification.claims());
        log.info("answer verified and persisted: status={}, claims={}, facts={}, mode={}",
                verification.status(), verification.claims().size(),
                verification.usedFactIds().size(), mode == null ? AnswerMode.STANDARD : mode);
        return verification;
    }

    private Map<Long, AnswerFactRow> loadFacts(AnswerPayload payload) {
        Set<Long> ids = new LinkedHashSet<>();
        if (payload != null && payload.claims() != null) {
            for (AnswerClaim claim : payload.claims()) {
                if (claim != null && claim.kind() == ClaimKind.PROJECT && claim.factId() != null) {
                    ids.add(claim.factId());
                }
            }
        }
        Map<Long, AnswerFactRow> facts = new HashMap<>();
        for (Long id : ids) {
            AnswerFactRow row = factMapper.findById(id);
            if (row != null) {
                facts.put(id, row);
            }
        }
        return facts;
    }
}
