package com.interviewcopilot.security.credential;

/**
 * 凭据保存选项（TASK-016）。
 *
 * <p>背景（基线 §9.2 + ADR-019）：CredMan 写入失败时**默认不保存**；
 * 只有在用户明确确认"接受降级为 DPAPI 用户级文件存储"后，才允许落盘。
 * 是否允许降级由调用方（TASK-017 的 API 层）依据用户确认结果构造本对象，
 * 服务层不做任何"静默降级"。
 *
 * @param allowDpapiFallback 是否允许在 CredMan 不可用/写入失败时降级到 DPAPI 文件
 */
public record CredentialSaveOptions(boolean allowDpapiFallback) {

    /** 默认：禁止降级（未经用户确认）。 */
    public static CredentialSaveOptions defaultDeny() {
        return new CredentialSaveOptions(false);
    }

    /** 用户已明确确认接受 DPAPI 降级存储。 */
    public static CredentialSaveOptions userConfirmedFallback() {
        return new CredentialSaveOptions(true);
    }
}
