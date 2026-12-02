package com.interviewcopilot.security.credential;

import java.nio.charset.StandardCharsets;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.sun.jna.Memory;
import com.sun.jna.Pointer;
import com.sun.jna.WString;
import com.sun.jna.ptr.PointerByReference;

/**
 * 基于 Windows Credential Manager 的 {@link SecretStore} 实现（TASK-015）。
 *
 * <p>调用 {@code CredWriteW / CredReadW / CredDeleteW / CredFree}；
 * 类型固定 {@code CRED_TYPE_GENERIC}、持久化固定 {@code CRED_PERSIST_LOCAL_MACHINE}。
 *
 * <p>错误语义：
 * <ul>
 *   <li>{@code CredReadW} 返回 {@code ERROR_NOT_FOUND} → {@code null}（不存在，不抛错）；</li>
 *   <li>{@code CredDeleteW} 返回 {@code ERROR_NOT_FOUND} → 返回 {@code false}（幂等成功）；</li>
 *   <li>其余失败 → {@link CredentialStoreException}，只带操作类型与错误码。</li>
 * </ul>
 */
class WinCredSecretStore implements SecretStore {

    private static final Logger log = LoggerFactory.getLogger(WinCredSecretStore.class);

    private final WinCredApi api;
    private final boolean available;

    WinCredSecretStore() {
        WinCredApi loaded = null;
        boolean ok = false;
        try {
            loaded = WinCredApi.INSTANCE;
            ok = true;
        } catch (UnsatisfiedLinkError | NoClassDefFoundError error) {
            // 非 Windows 或缺少 advapi32：降级为"不可用"，不阻塞应用启动（基线 §9.2）
            loaded = null;
            ok = false;
        }
        this.api = loaded;
        this.available = ok;
    }

    /** 测试用：注入自定义 API 实现。 */
    WinCredSecretStore(WinCredApi api) {
        this.api = api;
        this.available = api != null;
    }

    @Override
    public boolean available() {
        return available;
    }

    @Override
    public CredentialBackend backend() {
        return available ? CredentialBackend.WINDOWS_CREDENTIAL_MANAGER : CredentialBackend.UNAVAILABLE;
    }

    @Override
    public byte[] read(String target) {
        ensureAvailable(CredentialStoreException.Operation.READ);
        PointerByReference reference = new PointerByReference();
        boolean success = api.CredReadW(
                new WString(target), WinCredApi.CRED_TYPE_GENERIC, 0, reference);

        if (!success) {
            int error = WinCredApi.lastError();
            if (WinCredApi.isNotFound(error)) {
                return null;
            }
            throw new CredentialStoreException(
                    CredentialStoreException.Operation.READ, error,
                    "读取系统凭据失败（Win32 error=" + error + "）", null);
        }

        Pointer pointer = reference.getValue();
        try {
            WinCredApi.Credential credential = new WinCredApi.Credential(pointer);
            int size = credential.credentialBlobSize;
            if (size <= 0 || credential.credentialBlob == null) {
                return new byte[0];
            }
            return credential.credentialBlob.getByteArray(0, size);
        } finally {
            api.CredFree(pointer);
        }
    }

    @Override
    public void write(String target, String username, byte[] secret) {
        ensureAvailable(CredentialStoreException.Operation.WRITE);

        byte[] copy = secret == null ? new byte[0] : secret.clone();
        Memory memory = null;
        try {
            memory = WinCredApi.toMemory(copy);

            WinCredApi.Credential credential = new WinCredApi.Credential();
            credential.type = WinCredApi.CRED_TYPE_GENERIC;
            credential.targetName = new WString(target);
            credential.userName = new WString(username);
            credential.comment = new WString("Interview Copilot AI provider credential");
            credential.persist = WinCredApi.CRED_PERSIST_LOCAL_MACHINE;
            credential.credentialBlob = memory;
            credential.credentialBlobSize = copy.length;

            boolean success = api.CredWriteW(credential, 0);
            if (!success) {
                int error = WinCredApi.lastError();
                throw new CredentialStoreException(
                        CredentialStoreException.Operation.WRITE, error,
                        "写入系统凭据失败（Win32 error=" + error + "）", null);
            }
        } finally {
            WinCredApi.destroy(copy, memory);
        }
    }

    @Override
    public boolean delete(String target) {
        ensureAvailable(CredentialStoreException.Operation.DELETE);
        boolean success = api.CredDeleteW(new WString(target), WinCredApi.CRED_TYPE_GENERIC, 0);
        if (success) {
            return true;
        }
        int error = WinCredApi.lastError();
        if (WinCredApi.isNotFound(error)) {
            return false;
        }
        throw new CredentialStoreException(
                CredentialStoreException.Operation.DELETE, error,
                "删除系统凭据失败（Win32 error=" + error + "）", null);
    }

    @Override
    public java.util.List<String> listTargets() {
        if (!available) {
            return java.util.List.of();
        }
        com.sun.jna.ptr.IntByReference count = new com.sun.jna.ptr.IntByReference();
        PointerByReference credentials = new PointerByReference();
        boolean success = api.CredEnumerateW(
                new WString(MaskUtil.TARGET_PREFIX + "*"), 0, count, credentials);
        if (!success) {
            int error = WinCredApi.lastError();
            if (WinCredApi.isNotFound(error)) {
                return java.util.List.of();
            }
            log.debug("credential enumeration failed (win32={})", error);
            return java.util.List.of();
        }

        Pointer array = credentials.getValue();
        java.util.List<String> targets = new java.util.ArrayList<>();
        try {
            int size = count.getValue();
            Pointer[] entries = array.getPointerArray(0, size);
            for (Pointer entry : entries) {
                WinCredApi.Credential credential = new WinCredApi.Credential(entry);
                if (credential.targetName != null) {
                    String target = credential.targetName.toString();
                    if (target.startsWith(MaskUtil.TARGET_PREFIX)) {
                        targets.add(target);
                    }
                }
            }
        } catch (RuntimeException error) {
            log.debug("credential enumeration parse failed: {}", error.getClass().getSimpleName());
        } finally {
            api.CredFree(array);
        }
        return targets;
    }

    private void ensureAvailable(CredentialStoreException.Operation operation) {
        if (!available) {
            throw new CredentialStoreException(operation, -1, "当前环境不支持 Windows 凭据管理器", null);
        }
    }

    /** 供测试断言：把字节按 UTF-8 还原。 */
    static String decode(byte[] bytes) {
        return bytes == null ? null : new String(bytes, StandardCharsets.UTF_8);
    }
}
