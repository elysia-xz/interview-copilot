package com.interviewcopilot.security.credential;

/**
 * 凭据原始存储抽象（包内可见）。
 *
 * <p>存在的目的：把"平台 API 调用"与"锁定/幂等/错误映射"两类关注点分开，
 * 使并发与幂等语义可以脱离真实 Windows 凭据管理器被单元测试覆盖（UT-CRED-002）。
 */
interface SecretStore {

    /** 底层后端是否可用（非 Windows 或 DLL 加载失败时为 {@code false}）。 */
    boolean available();

    /**
     * 读取原始字节。
     *
     * @return {@code null} 表示凭据不存在
     * @throws CredentialStoreException 其他读取错误
     */
    byte[] read(String target);

    /**
     * 写入（存在则覆盖）。
     *
     * @throws CredentialStoreException 写入失败
     */
    void write(String target, String username, byte[] secret);

    /**
     * 删除。
     *
     * @return {@code true} 已删除；{@code false} 本就不存在（幂等成功）
     * @throws CredentialStoreException 删除失败
     */
    boolean delete(String target);

    /** 存储类型（供 {@link CredentialService#backend()} 使用）。 */
    CredentialBackend backend();

    /**
     * 枚举本存储中属于本产品的 target（TASK-016 启动清理用）。
     *
     * <p>默认返回空列表；仅支持枚举的后端（CredMan）覆盖。
     */
    default java.util.List<String> listTargets() {
        return java.util.List.of();
    }
}
