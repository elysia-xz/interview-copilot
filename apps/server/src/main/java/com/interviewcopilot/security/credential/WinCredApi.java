package com.interviewcopilot.security.credential;

import java.util.Arrays;

import com.sun.jna.Library;
import com.sun.jna.Memory;
import com.sun.jna.Native;
import com.sun.jna.Pointer;
import com.sun.jna.Structure;
import com.sun.jna.WString;
import com.sun.jna.platform.win32.Kernel32;
import com.sun.jna.platform.win32.WinBase;
import com.sun.jna.platform.win32.WinError;
import com.sun.jna.ptr.IntByReference;
import com.sun.jna.ptr.PointerByReference;

/**
 * advapi32 凭据管理 API 的 JNA 绑定（TASK-015）。
 *
 * <p><b>为何自己声明而不是用 JNA 内置封装</b>：任务卡/基线写作
 * {@code Advapi32Util.credRead/credWrite/credDelete}，但 JNA 5.19.1 的
 * {@code jna-platform} **并不包含** {@code WinCred} 类与上述方法
 * （已核对 Maven Central 与本地产物 SHA256 一致，均无该类）。
 * 因此这里用 JNA 直接声明等价的 Win32 API：{@code CredWriteW/CredReadW/CredDeleteW/CredFree}。
 * 依赖仍是 JNA 本身（基线 §2.2 已批准），未引入新技术栈。
 *
 * <p>安全要点：{@code CredentialBlob} 用堆内存承载 UTF-8 明文，用完立即清零并释放。
 */
interface WinCredApi extends Library {

    /** 通用凭据类型。 */
    int CRED_TYPE_GENERIC = 1;
    /** 持久化到本地计算机。 */
    int CRED_PERSIST_LOCAL_MACHINE = 2;

    WinCredApi INSTANCE = load();

    boolean CredWriteW(Credential credential, int flags);

    boolean CredReadW(WString targetName, int type, int flags, PointerByReference credential);

    boolean CredDeleteW(WString targetName, int type, int flags);

    /**
     * 枚举凭据（TASK-016 启动清理用）。
     *
     * @param filter 形如 {@code InterviewCopilot:ai-provider:*} 的通配过滤
     * @param count  输出条目数
     * @param credentials 输出 {@code PCREDENTIALW*} 数组指针
     */
    boolean CredEnumerateW(WString filter, int flags, IntByReference count, PointerByReference credentials);

    void CredFree(Pointer buffer);

    private static WinCredApi load() {
        // 仅在 Windows 上可用；非 Windows 时由调用方捕获 UnsatisfiedLinkError 并降级为"不可用"
        return Native.load("advapi32", WinCredApi.class);
    }

    /** {@code CREDENTIALW} 结构（字段顺序与 wincred.h 一致）。 */
    @Structure.FieldOrder({
            "flags",
            "type",
            "targetName",
            "comment",
            "lastWritten",
            "credentialBlobSize",
            "credentialBlob",
            "persist",
            "attributeCount",
            "attributes",
            "targetAlias",
            "userName"
    })
    class Credential extends Structure {

        public int flags;
        public int type;
        public WString targetName;
        public WString comment;
        public WinBase.FILETIME lastWritten;
        public int credentialBlobSize;
        public Pointer credentialBlob;
        public int persist;
        public int attributeCount;
        public Pointer attributes;
        public WString targetAlias;
        public WString userName;

        public Credential() {
            super();
        }

        /** 从 CredReadW 返回的指针读取。 */
        public Credential(Pointer pointer) {
            super(pointer);
            read();
        }
    }

    /** 读取失败的错误码（{@code ERROR_NOT_FOUND} 表示凭据不存在）。 */
    static int lastError() {
        return Kernel32.INSTANCE.GetLastError();
    }

    static boolean isNotFound(int errorCode) {
        return errorCode == WinError.ERROR_NOT_FOUND;
    }

    /** 把 UTF-8 明文放进堆内存；调用方必须 {@link #destroy(byte[], Memory)}。 */
    static Memory toMemory(byte[] secret) {
        Memory memory = new Memory(Math.max(1, secret.length));
        memory.write(0, secret, 0, secret.length);
        return memory;
    }

    /** 清零并释放：先覆盖堆内存，再清空数组引用内容。 */
    static void destroy(byte[] secret, Memory memory) {
        if (memory != null) {
            memory.clear();
            memory.close();
        }
        if (secret != null) {
            Arrays.fill(secret, (byte) 0);
        }
    }
}
