package com.interviewcopilot.ai;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import org.springframework.stereotype.Component;

import com.interviewcopilot.ai.adapter.model.CancellationToken;

/**
 * 取消令牌注册表（基线 §8）：{@code requestId → CancellationToken}。
 *
 * <p>语义：
 * <ul>
 *   <li>{@link #register(String)}：同 requestId 重复注册时返回**已存在**的令牌
 *       （避免并发重复请求产生两个上游流）；</li>
 *   <li>{@link #cancel(String)}：未注册返回 {@code false}（调用方可映射为 404）；</li>
 *   <li>{@link #complete(String)}：请求结束（成功/失败/取消）后注销，防止内存泄漏；</li>
 *   <li>线程安全：{@link ConcurrentHashMap} + 令牌自身同步。</li>
 * </ul>
 */
@Component
public class CancellationTokenRegistry {

    private final Map<String, CancellationToken> tokens = new ConcurrentHashMap<>();

    /** 注册并返回令牌；若已存在则返回已有实例。 */
    public CancellationToken register(String requestId) {
        requireRequestId(requestId);
        return tokens.computeIfAbsent(requestId, CancellationToken::new);
    }

    /**
     * 原子注册：已存在同 requestId 时返回 {@code null}（供"重复请求 409"判定）。
     *
     * <p>与 {@link #register} 的区别：{@code register} 是幂等取用，本方法用于**占位**。
     */
    public CancellationToken tryRegister(String requestId) {
        requireRequestId(requestId);
        CancellationToken token = new CancellationToken(requestId);
        CancellationToken existing = tokens.putIfAbsent(requestId, token);
        return existing == null ? token : null;
    }

    /** 查询令牌（可能为 {@code null}）。 */
    public CancellationToken get(String requestId) {
        return requestId == null ? null : tokens.get(requestId);
    }

    /**
     * 取消请求。
     *
     * @return {@code true} 已触发取消；{@code false} 未注册（可能已完成/已取消）
     */
    public boolean cancel(String requestId) {
        CancellationToken token = get(requestId);
        if (token == null) {
            return false;
        }
        return token.cancel();
    }

    /** 注销（请求结束后调用）。 */
    public void complete(String requestId) {
        if (requestId != null) {
            tokens.remove(requestId);
        }
    }

    /** 当前活跃请求数（诊断用）。 */
    public int activeCount() {
        return tokens.size();
    }

    private static void requireRequestId(String requestId) {
        if (requestId == null || requestId.isBlank()) {
            throw new IllegalArgumentException("requestId 不能为空");
        }
    }
}
