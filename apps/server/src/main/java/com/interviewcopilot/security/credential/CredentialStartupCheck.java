package com.interviewcopilot.security.credential;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

/**
 * 凭据后端启动自检（TASK-016）。
 *
 * <p>行为：
 * <ul>
 *   <li>探测凭据后端可用性（凭 {@link CredentialService#state()} 的快照），结果写日志；</li>
 *   <li>不可用/降级时只 WARN，**绝不抛异常**，不影响 {@code /health}（仍为 UP）；</li>
 *   <li>随后在后台线程触发一次孤儿凭据清理（失败只 WARN）。</li>
 * </ul>
 */
@Component
@Order(100)
public class CredentialStartupCheck implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(CredentialStartupCheck.class);

    private final CredentialService credentialService;
    private final CredentialOrphanCleaner orphanCleaner;

    public CredentialStartupCheck(
            CredentialService credentialService, CredentialOrphanCleaner orphanCleaner) {
        this.credentialService = credentialService;
        this.orphanCleaner = orphanCleaner;
    }

    @Override
    public void run(ApplicationArguments args) {
        CredentialBackendState state;
        try {
            state = credentialService.state();
        } catch (RuntimeException error) {
            log.warn("credential backend self-check failed: {}", error.getClass().getSimpleName());
            return;
        }

        if (state.windowsCredManAvailable()) {
            log.info(state.summary());
        } else if (state.degraded()) {
            log.warn("{}（降级保存需用户逐次确认）", state.summary());
        } else {
            log.warn("{}；保存 API Key 将被拒绝，请检查系统凭据服务", state.summary());
        }

        // 后台清理，避免拖慢启动
        Thread cleaner = new Thread(() -> {
            try {
                orphanCleaner.cleanOrphans();
            } catch (RuntimeException error) {
                log.warn("orphan cleanup failed: {}", error.getClass().getSimpleName());
            }
        }, "icp-credential-cleaner");
        cleaner.setDaemon(true);
        cleaner.start();
    }
}
