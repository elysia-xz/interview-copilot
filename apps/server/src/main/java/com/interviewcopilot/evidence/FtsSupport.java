package com.interviewcopilot.evidence;

import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * 证据索引能力探测与建表（TASK-065，ADR-021 §2.4）。
 *
 * <p><b>为什么不在 Flyway 迁移里创建 FTS5 虚表</b>：FTS5 依赖 SQLite 的编译选项。
 * 应用分发的是 `sqlite-jdbc` 自带的本地库，**开发机可用不代表打包环境可用**；
 * 一旦迁移里建表失败，整个应用起不来且难以回退。
 *
 * <p>因此改为启动时探测：
 * <ol>
 *   <li>执行 {@code CREATE VIRTUAL TABLE temp.__fts5_probe USING fts5(x)}；</li>
 *   <li>成功 → 创建正式虚表 {@link #FTS_TABLE} 与同步触发器，能力记为 {@code fts5=true}；</li>
 *   <li>失败 → 创建普通表 {@link #FALLBACK_TABLE} 作回退，检索走关键词/LIKE，能力记为 {@code fts5=false}。</li>
 * </ol>
 * 两条路径的**业务语义一致**（只是召回率不同），检索实现需同时支持。
 */
@Component
public class FtsSupport {

    /** 正式 FTS5 虚表名。 */
    public static final String FTS_TABLE = "project_fact_fts";

    /** 回退索引表名（FTS5 不可用时使用）。 */
    public static final String FALLBACK_TABLE = "project_fact_index";

    private static final Logger log = LoggerFactory.getLogger(FtsSupport.class);

    private final JdbcTemplate jdbcTemplate;

    private volatile Boolean available;

    public FtsSupport(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    /**
     * 探测当前连接上的 SQLite 是否支持 FTS5。
     *
     * <p>用 `temp` 库建虚表做探针：即使失败也不会在业务库留下垃圾对象。
     */
    public boolean detect() {
        try {
            jdbcTemplate.execute("CREATE VIRTUAL TABLE temp.__fts5_probe USING fts5(x)");
            jdbcTemplate.execute("DROP TABLE IF EXISTS temp.__fts5_probe");
            return true;
        } catch (RuntimeException error) {
            // 只记类型，不把 SQLite 错误串（可能含路径）写进日志
            log.warn("fts5 not available: {}", error.getClass().getSimpleName());
            return false;
        }
    }

    /** 探测并缓存结果。 */
    public boolean probe() {
        Boolean cached = available;
        if (cached == null) {
            synchronized (this) {
                if (available == null) {
                    available = detect();
                }
                cached = available;
            }
        }
        return Boolean.TRUE.equals(cached);
    }

    /** 当前能力（未探测过则为 false，调用方应先 {@link #probe()}）。 */
    public boolean isAvailable() {
        return Boolean.TRUE.equals(available);
    }

    /** 供测试注入结果。 */
    void override(boolean value) {
        this.available = value;
    }

    /**
     * 确保证据索引结构存在（幂等）。
     *
     * @param fts5 是否可用 FTS5
     */
    public void ensureSchema(boolean fts5) {
        // 记录**实际选定**的后端：tables()/summary() 必须与建表结果一致，
        // 不能依赖 probe() 的缓存值（回退路径下二者可能不同）。
        this.available = fts5;
        if (fts5) {
            jdbcTemplate.execute("""
                    CREATE VIRTUAL TABLE IF NOT EXISTS project_fact_fts
                    USING fts5(fact_id UNINDEXED, content, tech_terms, tokenize='unicode61')
                    """);
            // 触发器：事实增删改时同步索引，保证"删除即不可检索"
            jdbcTemplate.execute("""
                    CREATE TRIGGER IF NOT EXISTS trg_fact_fts_ai AFTER INSERT ON project_fact
                    WHEN new.confirm_status IN ('PENDING','CONFIRMED') AND new.source_type <> 'AI_INFERRED'
                    BEGIN
                      INSERT INTO project_fact_fts(fact_id, content, tech_terms)
                      VALUES (new.id, new.content, COALESCE(new.tech_terms,''));
                    END
                    """);
            jdbcTemplate.execute("""
                    CREATE TRIGGER IF NOT EXISTS trg_fact_fts_ad AFTER DELETE ON project_fact
                    BEGIN
                      DELETE FROM project_fact_fts WHERE fact_id = old.id;
                    END
                    """);
            jdbcTemplate.execute("""
                    CREATE TRIGGER IF NOT EXISTS trg_fact_fts_au AFTER UPDATE ON project_fact
                    BEGIN
                      DELETE FROM project_fact_fts WHERE fact_id = old.id;
                      INSERT INTO project_fact_fts(fact_id, content, tech_terms)
                      SELECT new.id, new.content, COALESCE(new.tech_terms,'')
                      WHERE new.confirm_status IN ('PENDING','CONFIRMED') AND new.source_type <> 'AI_INFERRED';
                    END
                    """);
            log.info("evidence index ready: backend=fts5");
            return;
        }

        jdbcTemplate.execute("""
                CREATE TABLE IF NOT EXISTS project_fact_index (
                    fact_id    INTEGER PRIMARY KEY,
                    content    TEXT NOT NULL,
                    tech_terms TEXT,
                    updated_at TEXT NOT NULL DEFAULT (strftime('%Y-%m-%dT%H:%M:%fZ','now'))
                )
                """);
        // 回退索引同样必须有同步触发器，否则 TASK-076 的 LIKE 检索会漏掉新事实/删不掉旧事实。
        jdbcTemplate.execute("""
                CREATE TRIGGER IF NOT EXISTS trg_fact_idx_ai AFTER INSERT ON project_fact
                WHEN new.confirm_status IN ('PENDING','CONFIRMED')
                  AND new.source_type NOT IN ('AI_INFERRED','GENERAL_KNOWLEDGE')
                  AND (new.confirm_status = 'CONFIRMED' OR new.source_type = 'RESUME_EXTRACTED')
                BEGIN
                  INSERT OR REPLACE INTO project_fact_index(fact_id, content, tech_terms)
                  VALUES (new.id, new.content, COALESCE(new.tech_terms,''));
                END
                """);
        jdbcTemplate.execute("""
                CREATE TRIGGER IF NOT EXISTS trg_fact_idx_ad AFTER DELETE ON project_fact
                BEGIN
                  DELETE FROM project_fact_index WHERE fact_id = old.id;
                END
                """);
        jdbcTemplate.execute("""
                CREATE TRIGGER IF NOT EXISTS trg_fact_idx_au AFTER UPDATE ON project_fact
                BEGIN
                  DELETE FROM project_fact_index WHERE fact_id = old.id;
                  INSERT OR REPLACE INTO project_fact_index(fact_id, content, tech_terms)
                  SELECT new.id, new.content, COALESCE(new.tech_terms,'')
                  WHERE new.confirm_status IN ('PENDING','CONFIRMED')
                    AND new.source_type NOT IN ('AI_INFERRED','GENERAL_KNOWLEDGE')
                    AND (new.confirm_status = 'CONFIRMED' OR new.source_type = 'RESUME_EXTRACTED');
                END
                """);
        // 兼容从旧版本升级（回退表此前没有触发器）：启动时补灌当前合法事实。
        jdbcTemplate.execute("""
                INSERT OR REPLACE INTO project_fact_index(fact_id, content, tech_terms)
                SELECT id, content, COALESCE(tech_terms,'')
                FROM project_fact
                WHERE confirm_status IN ('PENDING','CONFIRMED')
                  AND source_type NOT IN ('AI_INFERRED','GENERAL_KNOWLEDGE')
                  AND (confirm_status = 'CONFIRMED' OR source_type = 'RESUME_EXTRACTED')
                """);
        log.info("evidence index ready: backend=fallback(like)");
    }

    /** 记录一次启动期能力摘要，便于用户在日志中确认（不含任何内容）。 */
    public String summary() {
        return isAvailable() ? "evidence index: fts5" : "evidence index: fallback";
    }

    /** 供诊断/测试：当前索引用到的表名。 */
    public List<String> tables() {
        return isAvailable() ? List.of(FTS_TABLE) : List.of(FALLBACK_TABLE);
    }
}
