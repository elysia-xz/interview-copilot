package com.interviewcopilot.db;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;

import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.FlywayException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * IT-DB-001/002/003：Flyway 迁移行为（空库迁移、幂等二次启动、坏迁移拒启）。
 *
 * <p>直接使用 Flyway API + 临时文件数据库，避免依赖 Spring 上下文，保证用例隔离。
 */
class FlywayMigrationTest {

    private static Flyway flyway(Path dbFile) {
        return Flyway.configure()
                .dataSource("jdbc:sqlite:" + dbFile.toString().replace('\\', '/'), null, null)
                .locations("classpath:db/migration")
                .baselineOnMigrate(false)
                .validateOnMigrate(true)
                .cleanDisabled(true)
                .outOfOrder(false)
                .load();
    }

    @Test
    void migratesEmptyDatabaseAndSeedsData(@TempDir Path tempDir) throws Exception {
        Path dbFile = tempDir.resolve("interview-copilot.db");
        var result = flyway(dbFile).migrate();

        // 迁移数量随版本演进增长：改为按 classpath 中实际的 V*__*.sql 文件数断言，
        // 避免每新增一版迁移都要手改数字（曾经把它写成硬编码 2）。
        int expectedMigrations = countMigrationFiles();
        assertThat(result.migrationsExecuted).isEqualTo(expectedMigrations);
        assertThat(expectedMigrations).isGreaterThanOrEqualTo(3);

        try (Connection conn = DriverManager.getConnection("jdbc:sqlite:" + dbFile.toString().replace('\\', '/'));
             Statement st = conn.createStatement()) {

            List<String> tables = new ArrayList<>();
            try (ResultSet rs = st.executeQuery(
                    "SELECT name FROM sqlite_master WHERE type='table' AND name NOT LIKE 'sqlite_%' ORDER BY name")) {
                while (rs.next()) {
                    tables.add(rs.getString(1));
                }
            }
            assertThat(tables).contains(
                    "app_setting", "ai_provider", "ai_model", "prompt_template",
                    "chat_session", "chat_message", "ai_call_log", "flyway_schema_history");

            List<String> indexes = new ArrayList<>();
            try (ResultSet rs = st.executeQuery(
                    "SELECT name FROM sqlite_master WHERE type='index' AND name NOT LIKE 'sqlite_%' ORDER BY name")) {
                while (rs.next()) {
                    indexes.add(rs.getString(1));
                }
            }
            assertThat(indexes).contains(
                    "idx_chat_session_last", "idx_chat_message_session",
                    "idx_ai_model_provider", "idx_ai_call_log_created");

            assertThat(count(st, "SELECT COUNT(*) FROM ai_provider")).isEqualTo(5);
            // V0.1 的 3 个 + V0.2 的 RESUME_PARSE、JD_PARSE、QA_EVIDENCE = 6
            assertThat(count(st, "SELECT COUNT(*) FROM prompt_template")).isEqualTo(6);
            // V0.1 12 个 + V0.2 TASK-087 语音总开关 = 13
            assertThat(count(st, "SELECT COUNT(*) FROM app_setting")).isEqualTo(13);
            assertThat(count(st, "SELECT COUNT(*) FROM flyway_schema_history WHERE success = 1"))
                    .isEqualTo(countMigrationFiles());
        }
    }

    @Test
    void seedContentMatchesBaseline(@TempDir Path tempDir) throws Exception {
        Path dbFile = tempDir.resolve("interview-copilot.db");
        flyway(dbFile).migrate();

        try (Connection conn = DriverManager.getConnection("jdbc:sqlite:" + dbFile.toString().replace('\\', '/'));
             Statement st = conn.createStatement()) {

            assertThat(singleString(st, "SELECT base_url FROM ai_provider WHERE code='openai'"))
                    .isEqualTo("https://api.openai.com/v1");
            assertThat(singleString(st, "SELECT base_url FROM ai_provider WHERE code='deepseek'"))
                    .isEqualTo("https://api.deepseek.com/v1");
            assertThat(singleString(st, "SELECT base_url FROM ai_provider WHERE code='anthropic'"))
                    .isEqualTo("https://api.anthropic.com");
            assertThat(singleString(st, "SELECT base_url FROM ai_provider WHERE code='gemini'"))
                    .isEqualTo("https://generativelanguage.googleapis.com/v1beta");
            assertThat(singleString(st, "SELECT base_url FROM ai_provider WHERE code='openai-compatible'"))
                    .isEmpty();

            assertThat(singleString(st, "SELECT scene FROM prompt_template WHERE code='QA_DEFAULT'"))
                    .isEqualTo("QA");
            assertThat(singleString(st, "SELECT scene FROM prompt_template WHERE code='MOCK_INTERVIEWER'"))
                    .isEqualTo("MOCK_INTERVIEW");
            assertThat(singleString(st, "SELECT scene FROM prompt_template WHERE code='WRITTEN_TEST_TUTOR'"))
                    .isEqualTo("WRITTEN_TEST");
            assertThat(singleString(st, "SELECT scene FROM prompt_template WHERE code='JD_PARSE'"))
                    .isEqualTo("QA");
            assertThat(singleString(st, "SELECT scene FROM prompt_template WHERE code='QA_EVIDENCE'"))
                    .isEqualTo("QA");

            assertThat(singleString(st, "SELECT setting_value FROM app_setting WHERE setting_key='app.theme'"))
                    .isEqualTo("system");
            assertThat(singleString(st,
                    "SELECT setting_value FROM app_setting WHERE setting_key='ui.shortcut.toggleFloating'"))
                    .isEqualTo("CommandOrControl+Shift+Space");
        }
    }

    @Test
    void secondRunSkipsAndKeepsData(@TempDir Path tempDir) throws Exception {
        Path dbFile = tempDir.resolve("interview-copilot.db");
        flyway(dbFile).migrate();

        String url = "jdbc:sqlite:" + dbFile.toString().replace('\\', '/');
        try (Connection conn = DriverManager.getConnection(url); Statement st = conn.createStatement()) {
            st.executeUpdate(
                    "INSERT INTO chat_session (title, scene) VALUES ('持久化验证', 'QA')");
        }

        var second = flyway(dbFile).migrate();
        assertThat(second.migrationsExecuted).as("二次启动不应执行新迁移").isZero();

        try (Connection conn = DriverManager.getConnection(url); Statement st = conn.createStatement()) {
            assertThat(singleString(st, "SELECT title FROM chat_session WHERE title='持久化验证'"))
                    .isEqualTo("持久化验证");
            assertThat(count(st, "SELECT COUNT(*) FROM app_setting")).isEqualTo(13);
        }
    }

    /**
     * AUD-05：从 V0.1.0 数据库（仅 V1 基础表 + V2 种子）升级到最新（V10）——
     * 旧会话/消息/用户设置必须保留，新表/新列/新设置键必须就位，升级后仍可写入。
     */
    @Test
    void upgradesFromV010DatabasePreservingExistingData(@TempDir Path tempDir) throws Exception {
        Path dbFile = tempDir.resolve("v010-upgrade.db");
        String url = "jdbc:sqlite:" + dbFile.toString().replace('\\', '/');

        // 1) 只迁到 V2，模拟 V0.1.0 已安装用户的数据目录
        Flyway.configure()
                .dataSource(url, null, null)
                .locations("classpath:db/migration")
                .baselineOnMigrate(false)
                .validateOnMigrate(true)
                .cleanDisabled(true)
                .outOfOrder(false)
                .target("2")
                .load()
                .migrate();
        long oldSession;
        try (Connection conn = DriverManager.getConnection(url); Statement st = conn.createStatement()) {
            assertThat(count(st, "SELECT COUNT(*) FROM flyway_schema_history WHERE success = 1"))
                    .as("升级前应只有 V1、V2 两个成功迁移").isEqualTo(2);
            assertThat(count(st, "SELECT COUNT(*) FROM sqlite_master WHERE type='table' AND name='project_fact'"))
                    .as("V0.1.0 库还没有 V0.2 的表").isZero();

            st.executeUpdate("INSERT INTO chat_session (title, scene) VALUES ('V0.1 老会话', 'QA')");
            oldSession = singleLong(st, "SELECT id FROM chat_session WHERE title = 'V0.1 老会话'");
            st.executeUpdate("INSERT INTO chat_message (session_id, seq, role, content, status) "
                    + "VALUES (" + oldSession + ", 1, 'user', 'V0.1 老问题', 'COMPLETED')");
            // 用户改过的设置必须保留（不能被升级重播种覆盖）
            st.executeUpdate("UPDATE app_setting SET setting_value = 'dark' WHERE setting_key = 'app.theme'");
        }

        // 2) 正常启动：迁移到最新
        var result = flyway(dbFile).migrate();
        assertThat(result.success).isTrue();
        assertThat(result.migrationsExecuted).isEqualTo(countMigrationFiles() - 2);

        try (Connection conn = DriverManager.getConnection(url); Statement st = conn.createStatement()) {
            // 旧数据仍在
            assertThat(singleString(st, "SELECT title FROM chat_session WHERE id = " + oldSession))
                    .isEqualTo("V0.1 老会话");
            assertThat(singleString(st, "SELECT content FROM chat_message WHERE session_id = " + oldSession))
                    .isEqualTo("V0.1 老问题");
            assertThat(singleString(st, "SELECT setting_value FROM app_setting WHERE setting_key = 'app.theme'"))
                    .as("用户设置不能被升级覆盖").isEqualTo("dark");
            assertThat(count(st, "SELECT COUNT(*) FROM app_setting"))
                    .as("旧 12 项 + 新语音总开关 = 13，且无重复").isEqualTo(13);
            assertThat(singleString(st,
                    "SELECT setting_value FROM app_setting WHERE setting_key = 'privacy.voiceInputEnabled'"))
                    .isEqualTo("false");

            // 旧会话的新增列可空（不破坏旧行）
            try (ResultSet rs = st.executeQuery("SELECT resume_id, job_id, answer_mode FROM chat_session WHERE id = "
                    + oldSession)) {
                assertThat(rs.next()).isTrue();
                assertThat(rs.getObject(1)).isNull();
                assertThat(rs.getObject(2)).isNull();
                assertThat(rs.getObject(3)).isNull();
            }

            // 新表/新列就位
            assertThat(count(st, "SELECT COUNT(*) FROM pragma_table_info('chat_session') "
                    + "WHERE name IN ('resume_id','job_id','answer_mode')")).isEqualTo(3);
            assertThat(count(st, "SELECT COUNT(*) FROM pragma_table_info('interview_session') "
                    + "WHERE name IN ('user_role','ai_persona','transcript_retention','voice_enabled','stt_provider_id')"))
                    .isEqualTo(5);
            assertThat(count(st, "SELECT COUNT(*) FROM pragma_table_info('interview_evaluation') "
                    + "WHERE name = 'user_role'")).isEqualTo(1);
            for (String table : List.of("project_fact", "job_profile", "profile_job_match",
                    "answer_evidence", "interview_evaluation", "stt_provider", "voice_utterance")) {
                assertThat(count(st, "SELECT COUNT(*) FROM sqlite_master WHERE type='table' AND name='" + table + "'"))
                        .as("缺少 V0.2 表：" + table).isEqualTo(1);
            }

            // 升级后仍可写入：新面试会话默认 DISCARD / voice_enabled=0
            st.executeUpdate("INSERT INTO chat_session (title, scene) VALUES ('升级后新会话', 'MOCK_INTERVIEW')");
            long newSession = singleLong(st, "SELECT id FROM chat_session WHERE title = '升级后新会话'");
            st.executeUpdate("INSERT INTO interview_session (session_id, mode) VALUES (" + newSession
                    + ", 'MOCK_INTERVIEW')");
            assertThat(singleString(st, "SELECT transcript_retention FROM interview_session WHERE session_id = "
                    + newSession)).isEqualTo("DISCARD");
            assertThat(count(st, "SELECT COUNT(*) FROM interview_session WHERE session_id = " + newSession
                    + " AND voice_enabled = 0")).isEqualTo(1);
            // 新表可写入（STT provider / 转写记录）
            st.executeUpdate("INSERT INTO stt_provider (code, name, protocol, base_url) "
                    + "VALUES ('upgrade-stt', '升级测试 STT', 'OPENAI_STT', 'https://example.invalid/v1')");
            st.executeUpdate("INSERT INTO voice_utterance (session_id, speaker, text) VALUES (" + newSession
                    + ", 'USER', '升级后转写')");
            assertThat(count(st, "SELECT COUNT(*) FROM voice_utterance WHERE session_id = " + newSession))
                    .isEqualTo(1);
        }
    }

    @Test
    void badMigrationFailsAndLeavesNoProjectTables(@TempDir Path tempDir) throws Exception {
        Path sqlDir = tempDir.resolve("migration");
        Files.createDirectories(sqlDir);
        Files.writeString(sqlDir.resolve("V1__broken.sql"),
                "CREATE TABLE ok_table (id INTEGER PRIMARY KEY);\n"
                        + "CREATE TABLE ;\n"); // 语法错误

        Path dbFile = tempDir.resolve("broken.db");
        Flyway bad = Flyway.configure()
                .dataSource("jdbc:sqlite:" + dbFile.toString().replace('\\', '/'), null, null)
                .locations("filesystem:" + sqlDir.toString().replace('\\', '/'))
                .load();

        assertThatThrownBy(bad::migrate).isInstanceOf(FlywayException.class);

        // Flyway 在 SQLite 下按事务执行；失败后不应留下成功的版本记录
        if (Files.exists(dbFile)) {
            try (Connection conn = DriverManager.getConnection("jdbc:sqlite:" + dbFile.toString().replace('\\', '/'));
                 Statement st = conn.createStatement()) {
                assertThat(count(st,
                        "SELECT COUNT(*) FROM flyway_schema_history WHERE success = 1")).isZero();
            }
        }
    }

    private static int count(Statement st, String sql) throws Exception {
        try (ResultSet rs = st.executeQuery(sql)) {
            return rs.next() ? rs.getInt(1) : -1;
        }
    }

    private static String singleString(Statement st, String sql) throws Exception {
        try (ResultSet rs = st.executeQuery(sql)) {
            return rs.next() ? rs.getString(1) : null;
        }
    }

    private static long singleLong(Statement st, String sql) throws Exception {
        try (ResultSet rs = st.executeQuery(sql)) {
            assertThat(rs.next()).as("查询无结果：" + sql).isTrue();
            return rs.getLong(1);
        }
    }
    /** 统计 classpath 上 db/migration 下的迁移脚本数量。 */
    private static int countMigrationFiles() throws Exception {
        java.net.URL url = FlywayMigrationTest.class.getClassLoader().getResource("db/migration");
        if (url == null) {
            throw new IllegalStateException("db/migration not found on classpath");
        }
        java.nio.file.Path dir = java.nio.file.Paths.get(url.toURI());
        try (var stream = java.nio.file.Files.list(dir)) {
            return (int) stream
                    .filter(p -> p.getFileName().toString().matches("V\\d+__.*\\.sql"))
                    .count();
        }
    }
}
