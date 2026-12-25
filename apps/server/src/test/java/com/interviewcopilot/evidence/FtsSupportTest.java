package com.interviewcopilot.evidence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;


import org.junit.jupiter.api.Test;
import org.springframework.dao.InvalidDataAccessResourceUsageException;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * UT-EVID-001：FTS5 能力探测与回退建表（TASK-065，ADR-021 §2.4）。
 *
 * <p>核心约定：**开发环境可用不代表打包环境可用**，所以必须"探测 + 回退"，
 * 且回退路径不得抛错、不得影响应用启动。
 */
class FtsSupportTest {

    @Test
    void detectReturnsTrueWhenFts5ProbeSucceeds() {
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        FtsSupport support = new FtsSupport(jdbc);

        assertThat(support.detect()).isTrue();
        // 探针使用 temp 库，避免在业务库留下对象
        verify(jdbc).execute("CREATE VIRTUAL TABLE temp.__fts5_probe USING fts5(x)");
        verify(jdbc).execute("DROP TABLE IF EXISTS temp.__fts5_probe");
    }

    @Test
    void detectReturnsFalseWhenFts5Unavailable() {
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        // execute(String) 返回 void，必须用 doThrow 语法
        org.mockito.Mockito.doThrow(new InvalidDataAccessResourceUsageException("no such module: fts5"))
                .when(jdbc).execute(anyString());
        FtsSupport support = new FtsSupport(jdbc);

        assertThat(support.detect()).isFalse();
        assertThat(support.isAvailable()).isFalse();
    }

    @Test
    void probeCachesResultSoProbeRunsOnce() {
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        FtsSupport support = new FtsSupport(jdbc);

        assertThat(support.probe()).isTrue();
        assertThat(support.probe()).isTrue();
        // 两次 probe 只应触发一次探针（一次 CREATE + 一次 DROP）
        verify(jdbc).execute("CREATE VIRTUAL TABLE temp.__fts5_probe USING fts5(x)");
    }

    @Test
    void ensureSchemaCreatesFtsTableAndTriggersWhenAvailable() {
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        FtsSupport support = new FtsSupport(jdbc);

        support.ensureSchema(true);

        // 虚表 + 三条同步触发器（insert/delete/update）
        verify(jdbc).execute(org.mockito.ArgumentMatchers.contains("CREATE VIRTUAL TABLE IF NOT EXISTS project_fact_fts"));
        verify(jdbc).execute(org.mockito.ArgumentMatchers.contains("trg_fact_fts_ai"));
        verify(jdbc).execute(org.mockito.ArgumentMatchers.contains("trg_fact_fts_ad"));
        verify(jdbc).execute(org.mockito.ArgumentMatchers.contains("trg_fact_fts_au"));
        // FTS5 可用时不应创建回退表
        verify(jdbc, never()).execute(org.mockito.ArgumentMatchers.contains("project_fact_index"));
        assertThat(support.tables()).containsExactly(FtsSupport.FTS_TABLE);
    }

    @Test
    void ensureSchemaCreatesFallbackTableWhenUnavailable() {
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        FtsSupport support = new FtsSupport(jdbc);

        support.ensureSchema(false);

        verify(jdbc).execute(org.mockito.ArgumentMatchers.contains("CREATE TABLE IF NOT EXISTS project_fact_index"));
        // 回退索引必须同步维护（TASK-076）：三条触发器 + 启动补灌
        verify(jdbc).execute(org.mockito.ArgumentMatchers.contains("trg_fact_idx_ai"));
        verify(jdbc).execute(org.mockito.ArgumentMatchers.contains("trg_fact_idx_ad"));
        verify(jdbc).execute(org.mockito.ArgumentMatchers.contains("trg_fact_idx_au"));
        verify(jdbc, org.mockito.Mockito.atLeastOnce())
                .execute(org.mockito.ArgumentMatchers.contains("INSERT OR REPLACE INTO project_fact_index"));
        // 回退路径不得创建 FTS 虚表
        verify(jdbc, never()).execute(org.mockito.ArgumentMatchers.contains("USING fts5"));
        assertThat(support.tables()).containsExactly(FtsSupport.FALLBACK_TABLE);
    }
}
