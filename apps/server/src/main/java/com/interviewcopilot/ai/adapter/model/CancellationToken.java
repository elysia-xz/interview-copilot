package com.interviewcopilot.ai.adapter.model;

import java.util.Objects;

/**
 * 拆分后的取消令牌（基线 §8：{@code requestId → CancellationToken}）。
 *
 * <p>用途：用户点击"取消"或客户端断开时，通知适配器**停止读取上游流**。
 * 适配器应在每次读取循环检查 {@link #isCancelled()}，并通过
 * {@link #onCancel(Runnable)} 注册"关闭底层连接"的回调。
 *
 * <p>线程安全：状态与监听器列表均使用同步块保护。
 */
public final class CancellationToken {

    private final String requestId;
    private final java.util.List<Runnable> listeners = new java.util.ArrayList<>(1);
    private volatile boolean cancelled;

    public CancellationToken(String requestId) {
        this.requestId = Objects.requireNonNull(requestId, "requestId");
    }

    public String requestId() {
        return requestId;
    }

    public boolean isCancelled() {
        return cancelled;
    }

    /**
     * 注册取消回调；若已取消则**立即**执行（避免竞态漏关闭）。
     */
    public void onCancel(Runnable listener) {
        if (listener == null) {
            return;
        }
        boolean runNow;
        synchronized (listeners) {
            if (cancelled) {
                runNow = true;
            } else {
                listeners.add(listener);
                runNow = false;
            }
        }
        if (runNow) {
            listener.run();
        }
    }

    /** 触发取消；重复调用无副作用，返回是否为首次取消。 */
    public boolean cancel() {
        java.util.List<Runnable> toRun;
        synchronized (listeners) {
            if (cancelled) {
                return false;
            }
            cancelled = true;
            toRun = new java.util.ArrayList<>(listeners);
            listeners.clear();
        }
        for (Runnable listener : toRun) {
            try {
                listener.run();
            } catch (RuntimeException ignored) {
                // 单个回调失败不应影响其他回调
            }
        }
        return true;
    }
}
