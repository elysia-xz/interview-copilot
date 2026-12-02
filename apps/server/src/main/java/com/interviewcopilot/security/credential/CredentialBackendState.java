package com.interviewcopilot.security.credential;

/**
 * 凭据后端运行状态（TASK-016）：进程内只读快照，供启动日志与 UI 展示降级横幅。
 *
 * <p>**不含任何密钥信息**：只有布尔标志与枚举。
 *
 * @param windowsCredManAvailable CredMan 是否可用
 * @param dpapiFallbackEnabled    配置是否允许降级（仍须用户逐次确认）
 * @param active                  当前生效后端
 */
public record CredentialBackendState(
        boolean windowsCredManAvailable,
        boolean dpapiFallbackEnabled,
        CredentialBackend active) {

    /** 是否处于降级（DPAPI 文件）状态。 */
    public boolean degraded() {
        return active == CredentialBackend.DPAPI_FILE;
    }

    /** 是否完全不可用（既无 CredMan 也未启用降级）。 */
    public boolean unavailable() {
        return active == CredentialBackend.UNAVAILABLE;
    }

    /** 供日志/UI 的一行中文说明（不含敏感信息）。 */
    public String summary() {
        if (active == CredentialBackend.WINDOWS_CREDENTIAL_MANAGER) {
            return "凭据存储：Windows 凭据管理器";
        }
        if (active == CredentialBackend.DPAPI_FILE) {
            return "凭据存储：已降级为 DPAPI 用户级加密文件（仅本机当前用户可解密）";
        }
        return "凭据存储：不可用（无法保存 API Key）";
    }
}
