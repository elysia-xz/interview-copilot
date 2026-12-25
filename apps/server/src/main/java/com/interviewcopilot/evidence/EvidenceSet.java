package com.interviewcopilot.evidence;

import java.util.List;

/** 证据集装配结果（TASK-076 / TASK-077 的输入）。 */
public record EvidenceSet(
        List<EvidenceFact> facts,
        List<JobRequirementEvidence> jobRequirements,
        EvidenceCoverage coverage) {
}
