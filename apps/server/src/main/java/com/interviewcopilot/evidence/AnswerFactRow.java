package com.interviewcopilot.evidence;

/** 核查器读取的事实行（含 tech_terms，用于语义支持校验）。 */
public record AnswerFactRow(
        long id,
        long resumeId,
        String category,
        String content,
        String techTerms,
        String sourceType,
        String confirmStatus) {
}
