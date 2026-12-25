package com.interviewcopilot.evidence;

/**
 * 证据集覆盖情况（TASK-076）。
 *
 * <p>只记录检索路径、数量与预算，不记录任何用户内容，也不提供百分比。
 */
public record EvidenceCoverage(
        boolean fts5,
        boolean usedFts,
        int topK,
        int keywordCount,
        int candidateCount,
        int topKCandidateCount,
        int returnedCount,
        int droppedByTopK,
        int droppedByBudget,
        int budgetTokens,
        int usedTokens,
        int jobRequirementCount,
        boolean hasEvidence) {
}
