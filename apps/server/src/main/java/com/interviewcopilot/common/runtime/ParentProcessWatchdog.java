package com.interviewcopilot.common.runtime;

import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.function.LongPredicate;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * AUD-06：父进程（Electron 主进程）异常退出/被强杀时的孤儿后端守护。
 *
 * <p>正常的应用退出由 Electron 的 {@code before-quit} → {@code POST /admin/shutdown} 处理；
 * 但 Electron 崩溃或被任务管理器强杀时不会走该路径，而 Windows 不会随父进程结束子进程树。
 * Electron 在 spawn 后端时注入 {@code ICP_PARENT_PID}，本守护每隔 {@code intervalMs}
 * 检查父进程是否仍存活；一旦消失就调用 {@code onParentGone}（由启动类执行 System.exit 触发
 * Spring 的 shutdown hook，优雅释放 SQLite 连接与端口），避免残留 {@code java.exe}。
 *
 * <p>独立后端（开发/测试/手工 java -jar）没有该环境变量，不启动守护，行为不变。
 */
public final class ParentProcessWatchdog {

    private static final Logger log = LoggerFactory.getLogger(ParentProcessWatchdog.class);

    public static final String ENV_PARENT_PID = "ICP_PARENT_PID";

    private final long parentPid;
    private final long intervalMs;
    private final LongPredicate alive;
    private final Runnable onParentGone;
    private ScheduledExecutorService scheduler;
    private volatile boolean fired;

    public ParentProcessWatchdog(long parentPid, long intervalMs, LongPredicate alive, Runnable onParentGone) {
        this.parentPid = parentPid;
        this.intervalMs = Math.max(1L, intervalMs);
        this.alive = alive;
        this.onParentGone = onParentGone;
    }

    /** 解析 ICP_PARENT_PID；缺失或非法返回 -1（表示不启用守护）。 */
    public static long parseParentPid(String raw) {
        if (raw == null || raw.isBlank()) {
            return -1L;
        }
        try {
            long value = Long.parseLong(raw.trim());
            return value > 0 ? value : -1L;
        } catch (NumberFormatException error) {
            return -1L;
        }
    }

    /** 启动守护（幂等：已启动时返回 false）；parentPid 非法时返回 false。 */
    public synchronized boolean start() {
        if (parentPid <= 0 || scheduler != null || fired) {
            return false;
        }
        scheduler = Executors.newSingleThreadScheduledExecutor(runnable -> {
            Thread thread = new Thread(runnable, "icp-parent-watchdog");
            thread.setDaemon(true);
            return thread;
        });
        scheduler.scheduleWithFixedDelay(this::check, intervalMs, intervalMs, TimeUnit.MILLISECONDS);
        return true;
    }

    private void check() {
        try {
            if (!alive.test(parentPid)) {
                log.warn("parent process pid={} is gone; shutting down orphan backend", parentPid);
                fired = true;
                stop();
                onParentGone.run();
            }
        } catch (RuntimeException error) {
            // 守护本身不能因为一次检查异常而退出；下一次继续检查
            log.warn("parent process watchdog check failed: {}", error.getClass().getSimpleName());
        }
    }

    public synchronized void stop() {
        if (scheduler != null) {
            scheduler.shutdownNow();
            scheduler = null;
        }
    }
}
