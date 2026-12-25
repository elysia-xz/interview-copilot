package com.interviewcopilot.evidence;

/** 一条 claim 的类型与核验结果（由 TASK-078 的事实核查器产生，状态机消费）。 */
public record ClaimVerdict(ClaimKind kind, ClaimSupport support) {
}
