package com.interviewcopilot.evidence;

import java.util.List;

/** 模型返回的结构化回答（TASK-078 输入）。 */
public record AnswerPayload(
        String answerMarkdown,
        List<Long> usedFactIds,
        List<AnswerClaim> claims,
        List<String> gaps,
        List<String> followUps) {
}
