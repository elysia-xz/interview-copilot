package com.interviewcopilot.security.credential;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.annotation.Order;
import org.springframework.core.env.Environment;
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
    private final Environment environment;
    private final CredentialOrphanCleaner orphanCleaner;

    public CredentialStartupCheck(
            CredentialService credentialService,
            CredentialOrphanCleaner orphanCleaner,
            Environment environment) {
        this.credentialService = credentialService;
        this.environment = environment;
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

        // 后台清理，避免拖慢启动。
        //
        // D-124：默认**只干跑记录**，不真正删除。原因见 CredentialOrphanCleaner#cleanOrphans(boolean)：
        // CredMan 条目按用户全局存在，数据库按数据目录隔离；@SpringBootTest 用临时数据目录启动时
        // 供应商列表为空，若直接删除会把用户真实环境的凭据一并抹掉。
        // 需要真正清理时通过 `icp.credential.orphan-cleanup-delete=true` 显式开启。
        boolean deleteOrphans = "true".equalsIgnoreCase(
                environment.getProperty("icp.credential.orphan-cleanup-delete", "false"));
        Thread cleaner = new Thread(() -> {
            try {
                orphanCleaner.cleanOrphans(deleteOrphans);
            } catch (RuntimeException error) {
                log.warn("orphan cleanup failed: {}", error.getClass().getSimpleName());
            }
        }, "icp-credential-cleaner");
        cleaner.setDaemon(true);
        cleaner.start();
    }
}
