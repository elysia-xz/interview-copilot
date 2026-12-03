package com.interviewcopilot.ai;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import com.interviewcopilot.ai.adapter.model.AiStreamEvent;
import com.interviewcopilot.ai.entity.AiCallLog;
import com.interviewcopilot.ai.repository.AiCallLogMapper;

/**
 * 用量记录器（TASK-027）。
 *
 * <p>职责：把一次调用的用量与结果写入 {@code ai_call_log}。
 *
 * <p>**隐私约束**（基线 §6.1）：日志表只存请求级元数据，
 * **绝不写入提示词或回答内容**。因此本类参数里根本没有 content 字段——
 * 从类型上杜绝误传。
 */
@Component
public class UsageRecorder {

    private static final Logger log = LoggerFactory.getLogger(UsageRecorder.class);

    private final AiCallLogMapper callLogMapper;
    private final TokenEstimator tokenEstimator;

    public UsageRecorder(AiCallLogMapper callLogMapper, TokenEstimator tokenEstimator) {
        this.callLogMapper = callLogMapper;
        this.tokenEstimator = tokenEstimator;
    }

    /**
     * 估算用量（上游未返回 usage 时使用）。
     *
     * @param promptText      提示词全文（仅用于**本地计数**，不落库）
     * @param completionText  已生成回答（同上）
     */
    public AiStreamEvent.Usage estimate(String promptText, String completionText) {
        return new AiStreamEvent.Usage(
                tokenEstimator.estimate(promptText),
                tokenEstimator.estimate(completionText),
                true);
    }

    /**
     * 写入一条调用日志。
     *
     * @param usage 可为 {@code null}（完全未产生用量时按 0 + estimated=1 记录）
     */
    public void record(
            String requestId,
            Long sessionId,
            Long messageId,
            String providerCode,
            String modelKey,
            String status,
            Integer httpStatus,
            String errorCode,
            AiStreamEvent.Usage usage,
            long latencyMs) {

        AiCallLog entry = new AiCallLog();
        entry.setRequestId(requestId);
        entry.setSessionId(sessionId);
        entry.setMessageId(messageId);
        entry.setProviderCode(providerCode);
        entry.setModelKey(modelKey);
        entry.setStatus(status);
        entry.setHttpStatus(httpStatus);
        entry.setErrorCode(errorCode);
        if (usage == null) {
            entry.setPromptTokens(0);
            entry.setCompletionTokens(0);
            entry.setTotalTokens(0);
            entry.setUsageEstimated(1);
        } else {
            entry.setPromptTokens(usage.promptTokens());
            entry.setCompletionTokens(usage.completionTokens());
            entry.setTotalTokens(usage.totalTokens());
            entry.setUsageEstimated(usage.estimated() ? 1 : 0);
        }
        entry.setLatencyMs((int) Math.max(0, latencyMs));

        try {
            callLogMapper.insert(entry);
        } catch (RuntimeException error) {
            // 日志失败不影响用户已经看到的回答
            log.warn("ai_call_log insert failed: {}", error.getClass().getSimpleName());
        }
    }
}
