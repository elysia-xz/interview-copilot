package com.interviewcopilot.evidence;

/** 结构化回答中的 claim 类型（ADR-022）。 */
public enum ClaimKind {
    /** 个人经历陈述：必须有 factId 并通过 C1–C5。 */
    PROJECT,
    /** 通用知识陈述：factId=null，不得写成个人经历。 */
    GENERAL
}
