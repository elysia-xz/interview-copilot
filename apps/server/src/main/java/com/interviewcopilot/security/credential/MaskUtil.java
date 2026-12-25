package com.interviewcopilot.security.credential;

import java.util.regex.Pattern;

import com.interviewcopilot.common.logging.LogMasker;

/**
 * 凭据相关的纯函数工具（TASK-015）：target 构造、provider code 校验、keyHint 生成、脱敏。
 *
 * <p>约束来源：
 * <ul>
 *   <li>target 固定为 {@code InterviewCopilot:ai-provider:<providerCode>}（基线 §9.1）；</li>
 *   <li>{@code keyHint} 仅在 Key 长度 ≥ 8 时取末 4 位，否则返回 {@code null}
 *       （SECURITY.md §5.5：短 Key 不提供提示，避免缩小猜测空间）；</li>
 *   <li>任何日志/错误信息必须经 {@link LogMasker} 脱敏。</li>
 * </ul>
 */
public final class MaskUtil {

    /** CredMan target 前缀（固定不可配置）。 */
    public static final String TARGET_PREFIX = "InterviewCopilot:ai-provider:";

    /**
     * STT 供应商凭据前缀（V0.2 TASK-084 / ADR-025）。
     * 与 AI 供应商前缀隔离：孤儿清理只枚举 {@link #TARGET_PREFIX}，不会误删 STT 凭据。
     */
    public static final String STT_TARGET_PREFIX = "InterviewCopilot:stt-provider:";

    /** 写入 CredMan 的用户名（固定，便于人工在凭据管理器中识别）。 */
    public static final String CREDENTIAL_USERNAME = "interview-copilot";

    /** 只有长度达到该值时 keyHint 才给出末 4 位。 */
    public static final int MIN_LENGTH_FOR_HINT = 8;

    private static final Pattern PROVIDER_CODE = Pattern.compile("^[a-z0-9][a-z0-9-]{0,63}$");

    private MaskUtil() {
    }

    /**
     * 构造 CredMan target。
     *
     * @throws IllegalArgumentException providerCode 不合法（调用方应转为 400）
     */
    public static String targetFor(String providerCode) {
        if (!isValidProviderCode(providerCode)) {
            throw new IllegalArgumentException("非法的 provider code");
        }
        return TARGET_PREFIX + providerCode;
    }

    /**
     * 构造 STT 供应商凭据 target：{@code InterviewCopilot:stt-provider:<code>}。
     *
     * @throws IllegalArgumentException code 不合法
     */
    public static String sttTargetFor(String sttProviderCode) {
        if (!isValidProviderCode(sttProviderCode)) {
            throw new IllegalArgumentException("非法的 STT provider code");
        }
        return STT_TARGET_PREFIX + sttProviderCode;
    }

    /** provider code 只允许小写字母、数字与连字符，长度 1–64，且不以连字符开头。 */
    public static boolean isValidProviderCode(String providerCode) {
        return providerCode != null && PROVIDER_CODE.matcher(providerCode).matches();
    }

    /**
     * 生成 {@code keyHint}：长度 ≥ 8 时返回末 4 位，否则返回 {@code null}。
     *
     * <p>返回值可直接写入 {@code ai_provider.key_hint}，也可直接作为 API 响应的
     * {@code keyHint} 字段（界面展示时的 {@code ****} 前缀由前端拼接）。
     */
    public static String keyHint(String apiKey) {
        if (apiKey == null || apiKey.length() < MIN_LENGTH_FOR_HINT) {
            return null;
        }
        return apiKey.substring(apiKey.length() - 4);
    }

    /** 日志脱敏（委托 TASK-006 的 {@link LogMasker}，保持全仓库规则一致）。 */
    public static String mask(String text) {
        return LogMasker.mask(text);
    }

    /** 密钥是否"看起来已配置"（非空且去除空白后非空）。 */
    public static boolean hasText(String value) {
        return value != null && !value.isBlank();
    }
}
