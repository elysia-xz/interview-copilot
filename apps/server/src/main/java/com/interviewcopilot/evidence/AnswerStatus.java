package com.interviewcopilot.evidence;

/** 回答状态（ADR-022 / TASK-077）。 */
public enum AnswerStatus {
    /** 全部个人经历陈述均被支持。 */
    SUPPORTED,
    /** 存在通过引用校验但未能完全验证的个人经历陈述。 */
    PARTIALLY_SUPPORTED,
    /** 存在被剥离/无法支撑的个人经历陈述。 */
    UNSUPPORTED,
    /** 没有个人经历陈述，只有通用知识。 */
    GENERAL_KNOWLEDGE
}
