package com.interviewcopilot.security.credential;

/**
 * 凭据存储层异常（包内可见）。
 *
 * <p>**绝不携带明文 Key**：只保留操作类型与 Win32 错误码，便于日志定位而不泄漏秘密。
 */
class CredentialStoreException extends RuntimeException {

    enum Operation {
        READ,
        WRITE,
        DELETE
    }

    private final Operation operation;
    private final int win32ErrorCode;

    CredentialStoreException(Operation operation, int win32ErrorCode, String message, Throwable cause) {
        super(message, cause);
        this.operation = operation;
        this.win32ErrorCode = win32ErrorCode;
    }

    Operation operation() {
        return operation;
    }

    int win32ErrorCode() {
        return win32ErrorCode;
    }
}
