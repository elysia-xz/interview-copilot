package com.interviewcopilot.common.logging;

import java.util.regex.Pattern;

/**
 * 日志脱敏工具（基线 §9.7）。
 *
 * <p>覆盖：供应商 Key（{@code sk-...}）、{@code Authorization: Bearer ...}、
 * {@code x-api-key}/{@code api-key} 头值、本地令牌头 {@code X-ICP-Token}、
 * 64 位十六进制令牌串、Windows 用户目录名。
 *
 * <p>原则：宁可多替换，也不能把密钥原样写进日志。
 */
public final class LogMasker {

    private static final String MASK = "****";

    private static final Pattern SK_KEY = Pattern.compile("\\bsk-[A-Za-z0-9_-]{6,}");
    private static final Pattern BEARER = Pattern.compile("(?i)(Bearer\\s+)[A-Za-z0-9._~+/=-]{6,}");
    private static final Pattern API_KEY_HEADER =
            Pattern.compile("(?i)((?:x-api-key|api-key)\\s*[:=]\\s*)[^\\s,;]+");
    private static final Pattern LOCAL_TOKEN_HEADER =
            Pattern.compile("(?i)(X-ICP-Token\\s*[:=]\\s*)[^\\s,;]+");
    private static final Pattern LONG_HEX = Pattern.compile("\\b[0-9a-fA-F]{32,}\\b");
    private static final Pattern WIN_USER_PATH =
            Pattern.compile("(?i)([A-Za-z]:\\\\Users\\\\)([^\\\\\\s\"]+)(\\\\)");

    private LogMasker() {
    }

    /** 对任意日志文本做脱敏；{@code null} 原样返回。 */
    public static String mask(String text) {
        if (text == null || text.isEmpty()) {
            return text;
        }
        String result = text;
        result = SK_KEY.matcher(result).replaceAll("sk-" + MASK);
        result = BEARER.matcher(result).replaceAll("$1" + MASK);
        result = API_KEY_HEADER.matcher(result).replaceAll("$1" + MASK);
        result = LOCAL_TOKEN_HEADER.matcher(result).replaceAll("$1" + MASK);
        result = LONG_HEX.matcher(result).replaceAll(MASK);
        result = WIN_USER_PATH.matcher(result).replaceAll("$1" + MASK + "$3");
        return result;
    }

    /** 仅保留密钥末 4 位用于展示（如 {@code f3a9}）；不足 4 位时整体掩码。 */
    public static String hint(String secret) {
        if (secret == null || secret.length() < 4) {
            return MASK;
        }
        return secret.substring(secret.length() - 4);
    }
}
