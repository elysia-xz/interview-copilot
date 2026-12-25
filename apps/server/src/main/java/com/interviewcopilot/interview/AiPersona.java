package com.interviewcopilot.interview;

import java.util.Locale;

/**
 * AI 扮演对象（TASK-081 / ADR-024）。
 *
 * <p>当前**只允许 SELF**（扮演用户本人）；不提供“理想候选人/IDEAL”等选项，
 * 避免诱导编造。数据库 CHECK 同样只允许 SELF。
 */
public enum AiPersona {

    SELF;

    /** 严格解析；空值默认 SELF，其他任何值（包括 IDEAL）都拒绝。 */
    public static AiPersona parse(String raw) {
        if (raw == null || raw.isBlank()) {
            return SELF;
        }
        if ("SELF".equals(raw.trim().toUpperCase(Locale.ROOT))) {
            return SELF;
        }
        throw new IllegalArgumentException("aiPersona 仅支持 SELF（不提供 IDEAL 等虚构候选人）");
    }
}
