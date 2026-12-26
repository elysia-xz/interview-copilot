package com.interviewcopilot.common.runtime;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

import org.junit.jupiter.api.Test;

/**
 * UT-AUD06-001：Electron 异常退出时孤儿 Java 后端的父进程守护（AUD-06）。
 *
 * <p>用可注入的存活判断与回调验证：父进程仍存活时不触发；父进程消失后触发 once；
 * 无效/缺失的 ICP_PARENT_PID 不启用（独立运行 java -jar 行为不变）。
 */
class ParentProcessWatchdogTest {

    @Test
    void firesOnceWhenParentProcessIsGone() throws Exception {
        AtomicBoolean alive = new AtomicBoolean(true);
        CountDownLatch gone = new CountDownLatch(1);
        ParentProcessWatchdog watchdog = new ParentProcessWatchdog(424242L, 10,
                pid -> alive.get(), gone::countDown);

        try {
            assertThat(watchdog.start()).isTrue();
            assertThat(gone.await(80, TimeUnit.MILLISECONDS))
                    .as("父进程存活期间不得触发").isFalse();
            alive.set(false);
            assertThat(gone.await(2, TimeUnit.SECONDS))
                    .as("父进程消失后应触发退出回调").isTrue();
            assertThat(gone.getCount()).isZero();
            assertThat(watchdog.start()).as("已触发退出后不得再次启动守护").isFalse();
        } finally {
            watchdog.stop();
        }
    }

    @Test
    void doesNotFireWhileParentIsAlive() throws Exception {
        CountDownLatch gone = new CountDownLatch(1);
        ParentProcessWatchdog watchdog = new ParentProcessWatchdog(424242L, 10,
                pid -> true, gone::countDown);
        try {
            assertThat(watchdog.start()).isTrue();
            assertThat(watchdog.start()).as("重复启动被忽略").isFalse();
            assertThat(gone.await(120, TimeUnit.MILLISECONDS)).isFalse();
        } finally {
            watchdog.stop();
        }
    }

    @Test
    void parseParentPidRejectsMissingAndInvalidValuesAndInvalidPidDoesNotStart() {
        assertThat(ParentProcessWatchdog.parseParentPid(null)).isEqualTo(-1L);
        assertThat(ParentProcessWatchdog.parseParentPid("")).isEqualTo(-1L);
        assertThat(ParentProcessWatchdog.parseParentPid("   ")).isEqualTo(-1L);
        assertThat(ParentProcessWatchdog.parseParentPid("not-a-pid")).isEqualTo(-1L);
        assertThat(ParentProcessWatchdog.parseParentPid("0")).isEqualTo(-1L);
        assertThat(ParentProcessWatchdog.parseParentPid("-5")).isEqualTo(-1L);
        assertThat(ParentProcessWatchdog.parseParentPid(" 12345 ")).isEqualTo(12345L);

        // 缺失 ICP_PARENT_PID（独立 java -jar / 测试）时不启动守护
        ParentProcessWatchdog watchdog = new ParentProcessWatchdog(-1L, 10,
                pid -> false, () -> { });
        assertThat(watchdog.start()).isFalse();
    }
}
