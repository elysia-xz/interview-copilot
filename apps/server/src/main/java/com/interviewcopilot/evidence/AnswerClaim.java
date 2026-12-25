package com.interviewcopilot.evidence;

/** 结构化回答中的一条 claim（ADR-022 L4）。 */
public record AnswerClaim(String text, Long factId, ClaimKind kind) {
}
