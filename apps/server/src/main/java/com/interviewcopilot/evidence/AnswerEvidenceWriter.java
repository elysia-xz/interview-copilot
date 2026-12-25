package com.interviewcopilot.evidence;

import java.util.List;

import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * 引用落库（TASK-078 / ADR-022 L5）。
 *
 * <p>对同一条 assistant 消息**全量替换** `answer_evidence`：先删旧行再按本次核验结果逐条写入，
 * 保证重复核查不产生重复引用；`fact_id` 只对仍可用的证据写入，冲突/无依据记录写 null
 * （避免把其他简历或已删除事实重新关联）。单个短事务，不包住 AI 调用。
 */
@Component
class AnswerEvidenceWriter {

    private final AnswerEvidenceMapper mapper;

    AnswerEvidenceWriter(AnswerEvidenceMapper mapper) {
        this.mapper = mapper;
    }

    @Transactional
    public void replace(long assistantMessageId, List<AnswerClaimCheck> checks) {
        mapper.deleteByAssistantMessage(assistantMessageId);
        if (checks == null) {
            return;
        }
        for (AnswerClaimCheck check : checks) {
            if (check == null) {
                continue;
            }
            Long factId = check.support() == ClaimSupport.UNSUPPORTED ? null : check.factId();
            mapper.insert(
                    assistantMessageId,
                    factId,
                    check.support().name(),
                    check.reason(),
                    truncate(check.text(), 500));
        }
    }

    private static String truncate(String value, int max) {
        if (value == null) {
            return null;
        }
        return value.length() <= max ? value : value.substring(0, max);
    }
}
