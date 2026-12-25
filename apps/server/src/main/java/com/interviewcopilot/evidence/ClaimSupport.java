package com.interviewcopilot.evidence;

/** 单条 claim 的核验结果（对应 answer_evidence.support_level 口径）。 */
public enum ClaimSupport {
    /** 通过全部校验（可确定支撑）。 */
    SUPPORTED,
    /** 引用合法但存在无法确定性验证/缺少量化依据的降级项。 */
    PARTIAL,
    /** 引用缺失、越权或已失效，应剥离。 */
    UNSUPPORTED,
    /** 通用知识，不作为个人经历依据。 */
    GENERAL
}
