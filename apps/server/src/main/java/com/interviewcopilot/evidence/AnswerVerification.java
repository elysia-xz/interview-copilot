package com.interviewcopilot.evidence;

import java.util.List;

/** 事实核查后的回答结果（TASK-078）。 */
public record AnswerVerification(
        AnswerStatus status,
        String answerMarkdown,
        List<Long> usedFactIds,
        List<AnswerClaimCheck> claims,
        List<String> gaps,
        List<String> followUps) {
}
