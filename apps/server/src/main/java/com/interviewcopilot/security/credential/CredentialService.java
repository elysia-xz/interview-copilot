package com.interviewcopilot.security.credential;

/**
 * 凭据服务：按供应商 code 管理 AI API Key 的原子能力（TASK-015）。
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
 *   <li>读取缺失/后端不可用 → {@code CONFIG_KEY_UNAVAILABLE}</li>
 * </ul>
 */
public interface CredentialService {

    /**
     * 保存或覆盖指定供应商的 API Key。
     *
     * @param providerCode 供应商标识（小写字母/数字/连字符）
     * @param apiKey       明文 Key（仅在内存中传递）
     * @throws com.interviewcopilot.common.error.BusinessException
     *         参数非法（{@code COMMON_VALIDATION_FAILED}）或写入失败（{@code CONFIG_CREDENTIAL_WRITE_FAILED}）
     */
    void save(String providerCode, String apiKey);

    /**
     * 读取指定供应商的 API Key。
     *
     * @return 明文 Key（调用方用完即弃）
     * @throws com.interviewcopilot.common.error.BusinessException
     *         未配置或后端不可用时 {@code CONFIG_KEY_UNAVAILABLE}
     */
    String load(String providerCode);

    /** 是否已保存可用凭据（只读探测，不返回明文）。 */
    boolean exists(String providerCode);

    /**
     * 删除指定供应商的凭据。
     *
     * <p>**幂等**：凭据本就不存在时视为成功（不抛错），避免重复删除导致前端报错。
     *
     * @throws com.interviewcopilot.common.error.BusinessException 删除失败（非"不存在"）时
     *         {@code CONFIG_CREDENTIAL_DELETE_FAILED}
     */
    void delete(String providerCode);

    /** 当前生效的存储后端。 */
    CredentialBackend backend();
}
