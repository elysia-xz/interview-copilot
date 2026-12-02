package com.interviewcopilot.admin;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;

import com.interviewcopilot.common.api.ApiResponse;

/**
 * 优雅关闭端点（TASK-011）。
 *
 * <p>由 Electron 主进程在退出时调用：{@code POST /api/v1/admin/shutdown}。
 * 受 {@code X-ICP-Token} 保护（非公开端点）。语义：
 * <ul>
 *   <li>先返回 {@code {ok:true}}，随后**异步**关闭 Spring 上下文，保证响应能刷出；</li>
 *   <li>幂等：重复调用始终返回 200 {@code {ok:true}}，但只触发一次关闭；</li>
 *   <li>关闭由 {@link ConfigurableApplicationContext#close()} 完成，
 *       触发 ShutdownHook（Hikari、日志等）。</li>
 * </ul>
 */
@RestController
public class ShutdownController {

    private static final Logger log = LoggerFactory.getLogger(ShutdownController.class);
    /** 留出响应刷出时间。 */
    private static final long CLOSE_DELAY_MS = 150;

    private final ConfigurableApplicationContext context;
    private final AtomicBoolean shutdownRequested = new AtomicBoolean(false);
    private final ExecutorService closer =
            Executors.newSingleThreadExecutor(r -> {
                Thread thread = new Thread(r, "icp-shutdown");
                thread.setDaemon(true);
                return thread;
            });

    public ShutdownController(ConfigurableApplicationContext context) {
        this.context = context;
    }

    @PostMapping("/admin/shutdown")
    public ApiResponse<ShutdownResponse> shutdown() {
        boolean firstRequest = shutdownRequested.compareAndSet(false, true);
        if (firstRequest) {
            log.info("shutdown requested by host process");
            closer.execute(this::closeAfterDelay);
        } else {
            log.info("shutdown already requested; ignoring duplicate call");
        }
        return ApiResponse.ok(new ShutdownResponse(true, firstRequest));
    }

    private void closeAfterDelay() {
        try {
            Thread.sleep(CLOSE_DELAY_MS);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
        }
        try {
            context.close();
        } catch (RuntimeException ex) {
            log.warn("error while closing application context: {}", ex.getClass().getSimpleName());
        }
    }

    /**
     * @param ok           固定 true（成功受理）
     * @param firstRequest 本次调用是否为首次触发关闭
     */
    public record ShutdownResponse(boolean ok, boolean firstRequest) {
    }
}
