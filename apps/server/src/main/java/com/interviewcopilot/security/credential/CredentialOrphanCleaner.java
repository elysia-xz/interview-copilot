package com.interviewcopilot.security.credential;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import com.interviewcopilot.provider.repository.AiProviderMapper;

/**
 * 启动后台清理（TASK-016，SECURITY.md §6.8）：删除数据库中已不存在的供应商遗留凭据。
 *
 * <p>安全约束：
 * <ul>
 *   <li>只处理 {@code InterviewCopilot:ai-provider:} 前缀的条目，**绝不动**其他应用的凭据；</li>
 *   <li>任何失败只 WARN，不阻塞启动（下次启动会重试）；</li>
 *   <li>只读取供应商 code 集合，不读取任何 Key。</li>
 * </ul>
 */
@Component
public class CredentialOrphanCleaner {

    private static final Logger log = LoggerFactory.getLogger(CredentialOrphanCleaner.class);

    private final WindowsCredentialManager windowsBackend;
    private final AiProviderMapper providerMapper;

    public CredentialOrphanCleaner(
            WindowsCredentialManager windowsBackend, AiProviderMapper providerMapper) {
        this.windowsBackend = windowsBackend;
        this.providerMapper = providerMapper;
    }

    /**
     * 执行一次清理。
     *
     * @return 被删除的孤儿 target 数量
     */
    public int cleanOrphans() {
        return cleanOrphans(true);
    }

    /**
     * 执行一次清理（显式指定是否真的删除）。
     *
     * <p><b>为什么需要 {@code delete=false} 的干跑模式（D-124）</b>：Windows 凭据库里
     * {@code InterviewCopilot:ai-provider:*} 是**按用户全局**存在的，而数据库是按数据目录隔离的。
     * {@code @SpringBootTest} 会用临时数据目录启动完整 Spring 上下文，此时库里没有任何供应商，
     * 若按"不在本库即孤儿"删除，就会把用户**真实安装环境**里的凭据全部删掉
     * （表现为"密钥莫名其妙消失、每次跑测试后都要重配"）。
     *
     * <p>因此默认只**记录候选**不删除；删除必须由配置显式开启，且仅应在确认
     * 当前数据目录就是该凭据库的唯一归属者时启用。
     *
     * @param delete {@code true} 才真正调用 {@code CredDeleteW}
     * @return 实际删除的数量（干跑模式恒为 0）
     */
    public int cleanOrphans(boolean delete) {
        if (!windowsBackend.windowsStoreAvailable()) {
            return 0;
        }

        List<String> targets;
        try {
            targets = windowsBackend.listTargets();
        } catch (RuntimeException error) {
            log.warn("orphan cleanup skipped: enumeration failed");
            return 0;
        }
        if (targets.isEmpty()) {
            return 0;
        }

        Set<String> knownCodes = new HashSet<>();
        try {
            providerMapper.listAll().forEach(provider -> knownCodes.add(provider.getCode()));
        } catch (RuntimeException error) {
            // 读不到数据库时宁可不清理，避免误删
            log.warn("orphan cleanup skipped: provider list unavailable");
            return 0;
        }

        int removed = 0;
        for (String target : targets) {
            String code;
            try {
                code = DpapiFallback.extractProviderCode(target);
            } catch (IllegalArgumentException illegal) {
                continue; // 不符合命名规则的条目不动
            }
            if (knownCodes.contains(code)) {
                continue;
            }
            if (!delete) {
                // 干跑：只记录，绝不删除（见方法注释 D-124）
                log.info("orphan credential candidate (dry-run, not deleted): provider code no longer exists");
                removed++;
                continue;
            }
            boolean deleted = windowsBackend.deleteTargetQuietly(target);
            if (deleted) {
                removed++;
                log.info("orphan credential removed (provider code no longer exists)");
            }
        }
        if (removed > 0) {
            log.info("orphan cleanup finished: removed={}", removed);
        }
        return removed;
    }
}
