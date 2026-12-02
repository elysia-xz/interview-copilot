package com.interviewcopilot.security.credential;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.interviewcopilot.common.error.BusinessException;
import com.interviewcopilot.common.error.ErrorCode;

/**
 * UT-CRED-002：并发写/删的串行语义、幂等删除、错误码映射（内存假存储，不接触真实系统凭据）。
 */
class WindowsCredentialManagerTest {

    /** 内存版 SecretStore：记录并发峰值，用于验证"按 code 串行"。 */
    static class InMemoryStore implements SecretStore {

        final Map<String, byte[]> data = new ConcurrentHashMap<>();
        final AtomicInteger concurrent = new AtomicInteger();
        final AtomicInteger maxConcurrent = new AtomicInteger();
        volatile boolean available = true;
        volatile RuntimeException writeFailure;
        volatile RuntimeException deleteFailure;
        volatile RuntimeException readFailure;

        @Override
        public boolean available() {
            return available;
        }

        @Override
        public byte[] read(String target) {
            simulateConcurrency();
            if (readFailure != null) {
                throw readFailure;
            }
            return data.get(target);
        }

        @Override
        public void write(String target, String username, byte[] secret) {
            simulateConcurrency();
            if (writeFailure != null) {
                throw writeFailure;
            }
            data.put(target, secret.clone());
        }

        @Override
        public boolean delete(String target) {
            simulateConcurrency();
            if (deleteFailure != null) {
                throw deleteFailure;
            }
            return data.remove(target) != null;
        }

        @Override
        public CredentialBackend backend() {
            return available
                    ? CredentialBackend.WINDOWS_CREDENTIAL_MANAGER
                    : CredentialBackend.UNAVAILABLE;
        }

        private void simulateConcurrency() {
            int now = concurrent.incrementAndGet();
            maxConcurrent.accumulateAndGet(now, Math::max);
            try {
                Thread.sleep(2);
            } catch (InterruptedException error) {
                Thread.currentThread().interrupt();
            } finally {
                concurrent.decrementAndGet();
            }
        }
    }

    private InMemoryStore store;
    private WindowsCredentialManager manager;

    @BeforeEach
    void setUp() {
        store = new InMemoryStore();
        manager = new WindowsCredentialManager(store);
    }

    @Test
    void saveThenLoadReturnsSameKey() {
        manager.save("openai", "sk-abcdefgh1234");
        assertThat(manager.load("openai")).isEqualTo("sk-abcdefgh1234");
        assertThat(manager.exists("openai")).isTrue();
        assertThat(manager.backend()).isEqualTo(CredentialBackend.WINDOWS_CREDENTIAL_MANAGER);
    }

    @Test
    void storesUnderBaselineTarget() {
        manager.save("deepseek", "sk-abcdefgh1234");
        assertThat(store.data).containsKey("InterviewCopilot:ai-provider:deepseek");
    }

    @Test
    void loadMissingRaisesKeyUnavailable() {
        assertThatThrownBy(() -> manager.load("openai"))
                .isInstanceOf(BusinessException.class)
                .satisfies(error -> assertThat(((BusinessException) error).code())
                        .isEqualTo(ErrorCode.CONFIG_KEY_UNAVAILABLE));
    }

    @Test
    void deleteMissingIsIdempotent() {
        manager.delete("openai"); // 不存在也不报错
        manager.delete("openai");
        assertThat(manager.exists("openai")).isFalse();
    }

    @Test
    void deleteRemovesCredential() {
        manager.save("openai", "sk-abcdefgh1234");
        manager.delete("openai");
        assertThat(manager.exists("openai")).isFalse();
        assertThat(store.data).doesNotContainKey("InterviewCopilot:ai-provider:openai");
    }

    @Test
    void writeFailureMapsToCredentialWriteFailed() {
        store.writeFailure = new CredentialStoreException(
                CredentialStoreException.Operation.WRITE, 5, "access denied", null);
        assertThatThrownBy(() -> manager.save("openai", "sk-abcdefgh1234"))
                .isInstanceOf(BusinessException.class)
                .satisfies(error -> assertThat(((BusinessException) error).code())
                        .isEqualTo(ErrorCode.CONFIG_CREDENTIAL_WRITE_FAILED));
    }

    @Test
    void deleteFailureMapsToCredentialDeleteFailed() {
        manager.save("openai", "sk-abcdefgh1234");
        store.deleteFailure = new CredentialStoreException(
                CredentialStoreException.Operation.DELETE, 5, "access denied", null);
        assertThatThrownBy(() -> manager.delete("openai"))
                .isInstanceOf(BusinessException.class)
                .satisfies(error -> assertThat(((BusinessException) error).code())
                        .isEqualTo(ErrorCode.CONFIG_CREDENTIAL_DELETE_FAILED));
    }

    @Test
    void readFailureMapsToKeyUnavailable() {
        store.readFailure = new CredentialStoreException(
                CredentialStoreException.Operation.READ, 5, "access denied", null);
        assertThatThrownBy(() -> manager.load("openai"))
                .isInstanceOf(BusinessException.class)
                .satisfies(error -> assertThat(((BusinessException) error).code())
                        .isEqualTo(ErrorCode.CONFIG_KEY_UNAVAILABLE));
    }

    @Test
    void unavailableBackendStillRejectsWrites() {
        store.available = false;
        assertThat(manager.backend()).isEqualTo(CredentialBackend.UNAVAILABLE);
        assertThatThrownBy(() -> manager.save("openai", "sk-abcdefgh1234"))
                .isInstanceOf(BusinessException.class)
                .satisfies(error -> assertThat(((BusinessException) error).code())
                        .isEqualTo(ErrorCode.CONFIG_CREDENTIAL_WRITE_FAILED));
    }

    @Test
    void invalidProviderCodeRejectedBeforeTouchingStore() {
        assertThatThrownBy(() -> manager.save("OpenAI", "sk-abcdefgh1234"))
                .isInstanceOf(BusinessException.class)
                .satisfies(error -> assertThat(((BusinessException) error).code())
                        .isEqualTo(ErrorCode.COMMON_VALIDATION_FAILED));
        assertThat(store.data).isEmpty();
    }

    @Test
    void blankOrShortKeyRejected() {
        assertThatThrownBy(() -> manager.save("openai", " "))
                .isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> manager.save("openai", "short"))
                .isInstanceOf(BusinessException.class);
        assertThat(store.data).isEmpty();
    }

    @Test
    void concurrentSavesOnSameCodeAreSerialized() throws Exception {
        int threads = 8;
        try (ExecutorService pool = Executors.newFixedThreadPool(threads)) {
            CountDownLatch start = new CountDownLatch(1);
            List<java.util.concurrent.Future<?>> futures = new ArrayList<>();
            for (int i = 0; i < threads; i++) {
                final int index = i;
                futures.add(pool.submit(() -> {
                    start.await();
                    manager.save("openai", "sk-concurrent-key-" + index);
                    return null;
                }));
            }
            start.countDown();
            for (java.util.concurrent.Future<?> future : futures) {
                future.get(10, TimeUnit.SECONDS);
            }
        }

        // 同一 code 的写操作必须串行：并发峰值恒为 1
        assertThat(store.maxConcurrent.get()).as("同 code 写操作应串行").isEqualTo(1);
        assertThat(manager.load("openai")).startsWith("sk-concurrent-key-");
    }

    @Test
    void concurrentWritesOnDifferentCodesMayRunInParallel() throws Exception {
        int threads = 4;
        try (ExecutorService pool = Executors.newFixedThreadPool(threads)) {
            CountDownLatch start = new CountDownLatch(1);
            List<java.util.concurrent.Future<?>> futures = new ArrayList<>();
            for (int i = 0; i < threads; i++) {
                final String code = "provider-" + i;
                futures.add(pool.submit(() -> {
                    start.await();
                    manager.save(code, "sk-parallel-key-" + code);
                    return null;
                }));
            }
            start.countDown();
            for (java.util.concurrent.Future<?> future : futures) {
                future.get(10, TimeUnit.SECONDS);
            }
        }

        assertThat(store.maxConcurrent.get()).as("不同 code 允许并行").isGreaterThan(1);
    }

    @Test
    void errorMessagesNeverContainPlainKey() {
        String secret = "sk-super-secret-value-1234";
        store.writeFailure = new CredentialStoreException(
                CredentialStoreException.Operation.WRITE, 5, "access denied", null);
        try {
            manager.save("openai", secret);
        } catch (BusinessException error) {
            assertThat(error.getMessage()).doesNotContain(secret);
            assertThat(String.valueOf(error.details())).doesNotContain(secret);
        }
    }
}
