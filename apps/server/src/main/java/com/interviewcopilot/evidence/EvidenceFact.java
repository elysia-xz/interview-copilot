package com.interviewcopilot.evidence;

/**
 * 证据集中的单条事实（TASK-076）。
 *
 * <p>只包含结构化事实与来源片段，不包含 `resume_document.content_text` 全文。
 */
public record EvidenceFact(
        long id,
        long resumeId,
        Long projectId,
        String projectName,
        String category,
        String content,
        String techTerms,
        String sourceType,
        String confirmStatus,
        String excerpt,
        String sourceKind) {
}
