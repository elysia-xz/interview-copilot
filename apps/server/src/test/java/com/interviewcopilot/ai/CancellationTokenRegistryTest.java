package com.interviewcopilot.ai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.Test;

import com.interviewcopilot.ai.adapter.model.CancellationToken;

/**
 * IT-AI-001：取消令牌与注册表的并发安全、取消后上游读取停止的语义。
 */
class CancellationTokenRegistryTest {

    @Test
    void registerReturnsSameTokenForSameRequestId() {
        CancellationTokenRegistry registry = new CancellationTokenRegistry();

        CancellationToken first = registry.register("req-1");
        CancellationToken second = registry.register("req-1");

        assertThat(first).isSameAs(second);
        assertThat(registry.activeCount()).isEqualTo(1);
    }

    @Test
    void cancelUnregisteredReturnsFalse() {
        CancellationTokenRegistry registry = new CancellationTokenRegistry();
        assertThat(registry.cancel("missing")).isFalse();
    }

    @Test
    void cancelTwiceIsIdempotent() {
        CancellationTokenRegistry registry = new CancellationTokenRegistry();
        registry.register("req-2");

        assertThat(registry.cancel("req-2")).isTrue();
        assertThat(registry.cancel("req-2")).as("重复取消返回 false").isFalse();
    }

    @Test
    void completeRemovesTokenSoLaterCancelFails() {
        CancellationTokenRegistry registry = new CancellationTokenRegistry();
        registry.register("req-3");
        registry.complete("req-3");

        assertThat(registry.activeCount()).isZero();
        assertThat(registry.cancel("req-3")).isFalse();
    }

    @Test
    void listenerRunsOnCancelAndLateRegistrationRunsImmediately() {
        CancellationToken token = new CancellationToken("req-4");
        AtomicInteger calls = new AtomicInteger();

        token.onCancel(calls::incrementAndGet);
        assertThat(calls.get()).isZero();

        token.cancel();
        assertThat(calls.get()).isEqualTo(1);

        // 已取消后再注册 → 立即执行，避免竞态漏关闭
        token.onCancel(calls::incrementAndGet);
        assertThat(calls.get()).isEqualTo(2);
    }

    @Test
    void adapterStopsReadingAfterCancel() {
        // 模拟适配器读取循环：每次迭代检查令牌
        CancellationToken token = new CancellationToken("req-5");
        List<String> read = new ArrayList<>();

        int i = 0;
        while (i < 1000) {
            if (token.isCancelled()) {
                break;
            }
            read.add("chunk-" + i);
            if (i == 2) {
                token.cancel(); // 模拟用户在第 3 个分片后取消
            }
            i++;
        }

        assertThat(read).hasSize(3);
        assertThat(token.isCancelled()).isTrue();
    }

    @Test
    void registryIsThreadSafeUnderConcurrentRegisterAndCancel() throws Exception {
        CancellationTokenRegistry registry = new CancellationTokenRegistry();
        int threads = 16;
        try (ExecutorService pool = Executors.newFixedThreadPool(threads)) {
            CountDownLatch start = new CountDownLatch(1);
            List<java.util.concurrent.Future<?>> futures = new ArrayList<>();
            for (int i = 0; i < threads; i++) {
                final int index = i;
                futures.add(pool.submit(() -> {
                    start.await();
                    String requestId = "req-" + (index % 4);
                    registry.register(requestId);
                    registry.cancel(requestId);
                    registry.complete(requestId);
                    return null;
                }));
            }
            start.countDown();
            for (java.util.concurrent.Future<?> future : futures) {
                future.get(10, TimeUnit.SECONDS);
            }
        }

        assertThat(registry.activeCount()).isZero();
    }

    @Test
    void blankRequestIdRejected() {
        CancellationTokenRegistry registry = new CancellationTokenRegistry();
        assertThatThrownBy(() -> registry.register(""))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> registry.register(null))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
