package com.interviewcopilot.security.credential;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;

import org.junit.jupiter.api.Test;

import com.interviewcopilot.provider.entity.AiProvider;
import com.interviewcopilot.provider.repository.AiProviderMapper;

/**
 * IT-CRED-004（替身部分）：孤儿清理的判定与容错。
 *
 * <p>用 Mockito 替身构造各种"异常/边界"场景，不依赖真实系统凭据：
 * <ul>
 *   <li>本产品前缀 + code 不存在 → 删除；</li>
 *   <li>code 仍存在 → 保留；</li>
 *   <li>非本产品前缀 → 不触碰；</li>
 *   <li>数据库不可用 / 枚举失败 → 放弃清理并返回 0，不抛错。</li>
 * </ul>
 */
class CredentialOrphanCleanerTest {

    private static AiProvider provider(String code) {
        AiProvider entity = new AiProvider();
        entity.setCode(code);
        return entity;
    }

    @Test
    void deletesOnlyUnknownCodesUnderOurPrefix() {
        WindowsCredentialManager credMan = mock(WindowsCredentialManager.class);
        AiProviderMapper mapper = mock(AiProviderMapper.class);

        when(credMan.windowsStoreAvailable()).thenReturn(true);
        when(credMan.listTargets()).thenReturn(List.of(
                MaskUtil.targetFor("openai"),      // 已知 → 保留
                MaskUtil.targetFor("removed-one"), // 未知 → 删除
                "OtherApp:some-secret"));          // 非本产品 → 不触碰
        when(mapper.listAll()).thenReturn(List.of(provider("openai")));
        when(credMan.deleteTargetQuietly(MaskUtil.targetFor("removed-one"))).thenReturn(true);

        int removed = new CredentialOrphanCleaner(credMan, mapper).cleanOrphans();

        assertThat(removed).isEqualTo(1);
        org.mockito.Mockito.verify(credMan, org.mockito.Mockito.never())
                .deleteTargetQuietly(MaskUtil.targetFor("openai"));
        org.mockito.Mockito.verify(credMan, org.mockito.Mockito.never())
                .deleteTargetQuietly("OtherApp:some-secret");
    }

    @Test
    void skipsWhenCredManUnavailable() {
        WindowsCredentialManager credMan = mock(WindowsCredentialManager.class);
        AiProviderMapper mapper = mock(AiProviderMapper.class);
        when(credMan.windowsStoreAvailable()).thenReturn(false);

        assertThat(new CredentialOrphanCleaner(credMan, mapper).cleanOrphans()).isZero();
    }

    @Test
    void skipsWhenEnumerationFails() {
        WindowsCredentialManager credMan = mock(WindowsCredentialManager.class);
        AiProviderMapper mapper = mock(AiProviderMapper.class);
        when(credMan.windowsStoreAvailable()).thenReturn(true);
        when(credMan.listTargets()).thenThrow(new IllegalStateException("boom"));

        assertThat(new CredentialOrphanCleaner(credMan, mapper).cleanOrphans()).isZero();
    }

    @Test
    void skipsWhenProviderListUnavailable() {
        WindowsCredentialManager credMan = mock(WindowsCredentialManager.class);
        AiProviderMapper mapper = mock(AiProviderMapper.class);
        when(credMan.windowsStoreAvailable()).thenReturn(true);
        when(credMan.listTargets()).thenReturn(List.of(MaskUtil.targetFor("some-code")));
        when(mapper.listAll()).thenThrow(new IllegalStateException("db down"));

        // 读不到已知集合时宁可不清理，避免误删
        assertThat(new CredentialOrphanCleaner(credMan, mapper).cleanOrphans()).isZero();
        org.mockito.Mockito.verify(credMan, org.mockito.Mockito.never())
                .deleteTargetQuietly(org.mockito.Mockito.anyString());
    }

    @Test
    void deleteFailureDoesNotThrow() {
        WindowsCredentialManager credMan = mock(WindowsCredentialManager.class);
        AiProviderMapper mapper = mock(AiProviderMapper.class);
        when(credMan.windowsStoreAvailable()).thenReturn(true);
        when(credMan.listTargets()).thenReturn(List.of(MaskUtil.targetFor("orphan-x")));
        when(mapper.listAll()).thenReturn(List.of());
        when(credMan.deleteTargetQuietly(MaskUtil.targetFor("orphan-x"))).thenReturn(false);

        // 删除失败仅 WARN，方法返回 0 且不抛错
        assertThat(new CredentialOrphanCleaner(credMan, mapper).cleanOrphans()).isZero();
    }
    /**
     * D-124 回归：干跑模式（默认）**只能记录，绝不能删除**。
     *
     * <p>背景：CredMan 条目按用户全局存在，数据库按数据目录隔离。`@SpringBootTest` 用临时目录
     * 启动时供应商列表为空，若默认删除，会把用户真实安装环境的凭据一并抹掉
     * （实际表现为"跑一次测试密钥就没了"）。
     */
    @Test
    void dryRunModeNeverDeletes() {
        WindowsCredentialManager credMan = mock(WindowsCredentialManager.class);
        AiProviderMapper mapper = mock(AiProviderMapper.class);

        when(credMan.windowsStoreAvailable()).thenReturn(true);
        when(credMan.listTargets()).thenReturn(List.of(
                MaskUtil.targetFor("openai"),
                MaskUtil.targetFor("real-user-provider")));
        // 临时数据目录里没有任何供应商 —— 这正是测试环境的真实形态
        when(mapper.listAll()).thenReturn(List.of());

        int removed = new CredentialOrphanCleaner(credMan, mapper).cleanOrphans(false);

        // 干跑：候选被记录（计数），但删除接口一次都不应被调用
        assertThat(removed).isEqualTo(2);
        verify(credMan, never()).deleteTargetQuietly(anyString());
    }

    @Test
    void dryRunLeavesKnownProvidersAlone() {
        WindowsCredentialManager credMan = mock(WindowsCredentialManager.class);
        AiProviderMapper mapper = mock(AiProviderMapper.class);
        when(credMan.windowsStoreAvailable()).thenReturn(true);
        when(credMan.listTargets()).thenReturn(List.of(MaskUtil.targetFor("openai")));
        when(mapper.listAll()).thenReturn(List.of(provider("openai")));

        assertThat(new CredentialOrphanCleaner(credMan, mapper).cleanOrphans(false)).isZero();
        verify(credMan, never()).deleteTargetQuietly(anyString());
    }
}