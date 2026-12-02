package com.interviewcopilot.security.credential;

/**
 * 凭据存储后端类型（供 API 与设置页展示，不泄漏实现细节）。
 *
 * <p>V0.1 只有两种取值：Windows 凭据管理器（首选）与"不可用"。
 * DPAPI 文件降级由 TASK-016 引入，届时新增 {@code DPAPI_FILE}。
 */
public enum CredentialBackend {

    /** Windows Credential Manager（首选，基线 §9.1）。 */
    WINDOWS_CREDENTIAL_MANAGER("wincred"),

    /** DPAPI 用户级加密文件（降级方案，ADR-019；仅在用户明确确认后使用）。 */
    DPAPI_FILE("dpapi"),

    /** 当前环境不可用（禁用保存并提示用户）。 */
    UNAVAILABLE("unavailable");

    private final String ref;

    CredentialBackend(String ref) {
        this.ref = ref;
    }

    /** 写入数据库 {@code ai_provider.credential_ref} 的取值。 */
    public String ref() {
        return ref;
    }
}
