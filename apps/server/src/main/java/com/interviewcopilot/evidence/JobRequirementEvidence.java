package com.interviewcopilot.evidence;

/** 与证据集一起装配的岗位要求（TASK-076；排除 REJECTED/DELETED 要求）。 */
public record JobRequirementEvidence(
        long id,
        String category,
        String skill,
        String level,
        String evidenceHint) {
}
