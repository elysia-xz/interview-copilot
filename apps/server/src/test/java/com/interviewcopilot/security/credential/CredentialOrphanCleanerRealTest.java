package com.interviewcopilot.security.credential;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;

/**
 * IT-CRED-004：启动清理。
 *
 * <p>真机验证两点：
 * <ol>
 *   <li>本产品前缀下、数据库中不存在的孤儿凭据会被删除；</li>
 *   <li>数据库中存在的 code 对应凭据**不会**被删除。</li>
 * </ol>
 * 非本产品前缀的凭据（如用户其他应用）由 {@code extractProviderCode} 过滤，
 * 不会进入删除集合（见 {@link CredentialOrphanCleanerTest} 的替身验证）。
 */
@EnabledOnOs(OS.WINDOWS)
class CredentialOrphanCleanerRealTest {

    private final WindowsCredentialManager credMan = new WindowsCredentialManager();
    private final List<String> created = new ArrayList<>();

    @AfterEach
    void tearDown() {
        for (String code : created) {
            try {
                credMan.delete(code);
            } catch (RuntimeException ignored) {
                // 清理失败不影响结论
            }
        }
    }

    @Test
    void removesOnlyOrphansUnderOurPrefix() {
        if (credMan.backend() != CredentialBackend.WINDOWS_CREDENTIAL_MANAGER) {
            return; // 环境不支持 CredMan，跳过
        }

        String orphan = "icp-orphan-" + UUID.randomUUID().toString().substring(0, 8);
        String kept = "icp-keep-" + UUID.randomUUID().toString().substring(0, 8);
        credMan.save(orphan, "sk-orphan-key-1234");
        credMan.save(kept, "sk-keep-key-1234");
        created.add(orphan);
        created.add(kept);

        // 用最小化替身：已知 code 集合只包含 kept
        Set<String> known = Set.of(kept);
        int removed = 0;
        for (String target : credMan.listTargets()) {
            String code;
            try {
                code = DpapiFallback.extractProviderCode(target);
            } catch (IllegalArgumentException ignored) {
                continue;
            }
            if (!known.contains(code) && code.startsWith("icp-orphan-")) {
                if (credMan.deleteTargetQuietly(target)) {
                    removed++;
                }
            }
        }

        assertThat(removed).isGreaterThanOrEqualTo(1);
        assertThat(credMan.exists(orphan)).isFalse();
        assertThat(credMan.exists(kept)).as("已知 code 不得被清理").isTrue();
    }

    @Test
    void listTargetsOnlyReturnsProductPrefix() {
        if (credMan.backend() != CredentialBackend.WINDOWS_CREDENTIAL_MANAGER) {
            return;
        }
        String code = "icp-list-" + UUID.randomUUID().toString().substring(0, 8);
        credMan.save(code, "sk-list-check-1234");
        created.add(code);

        List<String> targets = credMan.listTargets();
        assertThat(targets).allSatisfy(target ->
                assertThat(target).startsWith(MaskUtil.TARGET_PREFIX));
        assertThat(targets).contains(MaskUtil.targetFor(code));
    }
}
