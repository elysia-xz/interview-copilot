package com.interviewcopilot.security.credential;

/**
 * 凭据服务：按供应商 code 管理 AI API Key 的原子能力（TASK-015 建立，TASK-016 扩展降级/迁移）。
 *
 * <p>安全契约（基线 §9.1 / SECURITY.md §5.6）：
 * <ul>
 *   <li>明文 Key 只在方法调用期间存在于内存，**不落盘、不进日志、不回显**；</li>
 *   <li>实现不得在异常 message / details 中携带 Key；</li>
 *   <li>{@link #load(String)} 返回的字符串由调用方负责及时丢弃，不得长期缓存；</li>
 *   <li>本接口只做凭据原子操作；写库（{@code credential_ref}/{@code key_hint}）由 TASK-017 在事务内完成。</li>
 * </ul>
 *
 * <p>错误映射：
 * <ul>
 *   <li>写入失败 → {@code CONFIG_CREDENTIAL_WRITE_FAILED}</li>
 *   <li>删除失败 → {@code CONFIG_CREDENTIAL_DELETE_FAILED}</li>
 *   <li>读取缺失/后端不可用/密文损坏 → {@code CONFIG_KEY_UNAVAILABLE}</li>
 * </ul>
 */
public interface CredentialService {

    /**
     * 保存或覆盖指定供应商的 API Key（**默认禁止 DPAPI 降级**）。
     *
     * @param providerCode 供应商标识（小写字母/数字/连字符）
     * @param apiKey       明文 Key（仅在内存中传递）
     */
    default void save(String providerCode, String apiKey) {
        save(providerCode, apiKey, CredentialSaveOptions.defaultDeny());
    }

    /**
     * 保存或覆盖指定供应商的 API Key，可携带"用户是否确认降级"的选项。
     *
     * <p>默认实现忽略选项（等价于禁止降级）；支持 DPAPI 降级的实现会覆盖本方法。
     */
    default void save(String providerCode, String apiKey, CredentialSaveOptions options) {
        save(providerCode, apiKey);
    }

    /**
     * 读取指定供应商的 API Key。
     *
     * @return 明文 Key（调用方用完即弃）
     * @throws com.interviewcopilot.common.error.BusinessException
     *         未配置/后端不可用/密文损坏时 {@code CONFIG_KEY_UNAVAILABLE}
     */
    String load(String providerCode);

    /** 是否已保存可用凭据（只读探测，不返回明文）。 */
    boolean exists(String providerCode);

    /**
     * 删除指定供应商的凭据（**幂等**：不存在时视为成功）。
     *
     * @throws com.interviewcopilot.common.error.BusinessException 删除失败时
     *         {@code CONFIG_CREDENTIAL_DELETE_FAILED}
     */
    void delete(String providerCode);

    // ---- V0.2 TASK-084：STT 供应商凭据（独立前缀，ADR-025） ----

    /**
     * 保存或覆盖 STT 供应商的 API Key（target 前缀 {@code InterviewCopilot:stt-provider:}）。
     * 与 AI 供应商凭据互不影响（同一 code 可同时存在）。
     */
    void saveStt(String sttProviderCode, String apiKey);

    /** 读取 STT 供应商的 API Key；未配置时抛 {@code CONFIG_KEY_UNAVAILABLE}。 */
    String loadStt(String sttProviderCode);

    /** STT 供应商是否已保存可用凭据。 */
    boolean existsStt(String sttProviderCode);

    /** 删除 STT 供应商的凭据（幂等）。 */
    void deleteStt(String sttProviderCode);

    /** 当前生效的存储后端。 */
    CredentialBackend backend();

    /** 后端运行状态快照（供启动日志与 UI 降级横幅）。 */
    default CredentialBackendState state() {
        CredentialBackend active = backend();
        return new CredentialBackendState(
                active == CredentialBackend.WINDOWS_CREDENTIAL_MANAGER,
                false,
                active);
    }

    /**
     * 把 DPAPI 文件中的凭据迁移回 Windows 凭据管理器（TASK-016）。
     *
     * <p>语义：读 `.bin` → `credWrite` → 成功后删除 `.bin`；任一步失败则**保持原状**
     * （`.bin` 仍在、原凭据仍可读），并返回 {@code false}。
     *
     * @return {@code true} 迁移成功；{@code false} 无需迁移或迁移失败
     */
    default boolean migrateToCredentialManager(String providerCode) {
        return false;
    }
}
