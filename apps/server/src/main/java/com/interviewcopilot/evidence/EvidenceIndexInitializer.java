package com.interviewcopilot.evidence;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

/**
 * 启动时初始化证据索引（TASK-065）。
 *
 * <p>执行时机在 Flyway 迁移之后（数据源已就绪、`project_fact` 表已存在），
 * 因此这里只做**能力探测 + 幂等建表**，不参与迁移。
 */
@Component
public class EvidenceIndexInitializer implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(EvidenceIndexInitializer.class);

    private final FtsSupport ftsSupport;

    public EvidenceIndexInitializer(FtsSupport ftsSupport) {
        this.ftsSupport = ftsSupport;
    }

    @Override
    public void run(ApplicationArguments args) {
        boolean fts5 = ftsSupport.probe();
        try {
            ftsSupport.ensureSchema(fts5);
        } catch (RuntimeException error) {
            // 建表失败不能让应用起不来：降级为回退方案再试一次
            log.warn("evidence index init failed ({}), falling back", error.getClass().getSimpleName());
            ftsSupport.override(false);
            ftsSupport.ensureSchema(false);
        }
        log.info(ftsSupport.summary());
    }
}
