package com.interviewcopilot.evidence;

/**
 * 单条 claim 的核验记录（TASK-078）。
 *
 * @param text        claim 原文（截断后用于展示/落库）
 * @param factId      引用的 factId（GENERAL 为 null）
 * @param kind        PROJECT / GENERAL
 * @param support     SUPPORTED / PARTIAL / UNSUPPORTED / GENERAL
 * @param reason      可读原因（不含上游原始报文）
 * @param stripped    是否已从 answerMarkdown 中剥离
 */
public record AnswerClaimCheck(
        String text,
        Long factId,
        ClaimKind kind,
        ClaimSupport support,
        String reason,
        boolean stripped) {
}
