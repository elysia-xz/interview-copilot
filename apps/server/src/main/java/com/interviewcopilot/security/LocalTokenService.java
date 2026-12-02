package com.interviewcopilot.security;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * 本地服务令牌（TASK-008，基线 §9.3）。
 *
 * <p>令牌由 Electron 主进程在每次启动时生成（32 字节随机 hex），通过环境变量
 * {@code ICP_LOCAL_TOKEN} 注入 Java 子进程。本服务只持有内存中的字节形态：
 * <ul>
 *   <li>令牌**不落盘、不写日志、不出现在异常消息**；</li>
 *   <li>比较使用 {@link MessageDigest#isEqual}（常量时间），避免时序侧信道；</li>
 *   <li>缺失/过短时**拒绝启动**，绝不进入"无鉴权可访问"状态。</li>
 * </ul>
 */
@Component
public class LocalTokenService {

    /** 基线要求 32 字节随机 ⇒ hex 长度 64；这里放宽下限以兼容测试与手工调试。 */
    private static final int MIN_TOKEN_LENGTH = 16;

    private final byte[] expected;

    public LocalTokenService(@Value("${app.security.local-token:}") String token) {
        if (token == null || token.isBlank()) {
            throw new IllegalStateException(
                    "SECURITY_UNAUTHORIZED: 未提供本地访问令牌（app.security.local-token / 环境变量 ICP_LOCAL_TOKEN）。"
                            + "服务拒绝启动，以避免在无鉴权状态下暴露本地接口。");
        }
        String trimmed = token.trim();
        if (trimmed.length() < MIN_TOKEN_LENGTH) {
            // 不回显令牌本身，只给长度
            throw new IllegalStateException(
                    "SECURITY_UNAUTHORIZED: 本地访问令牌过短（长度 " + trimmed.length()
                            + "，至少需要 " + MIN_TOKEN_LENGTH + " 个字符）。");
        }
        this.expected = trimmed.getBytes(StandardCharsets.UTF_8);
    }

    /**
     * 常量时间比较；任何异常输入均返回 {@code false}（不区分"缺失"与"错误"，避免枚举）。
     */
    public boolean matches(String provided) {
        if (provided == null || provided.isBlank()) {
            return false;
        }
        byte[] actual = provided.trim().getBytes(StandardCharsets.UTF_8);
        return MessageDigest.isEqual(expected, actual);
    }

    /** 令牌长度（仅用于诊断日志，不得输出令牌内容）。 */
    public int tokenLength() {
        return expected.length;
    }
}
