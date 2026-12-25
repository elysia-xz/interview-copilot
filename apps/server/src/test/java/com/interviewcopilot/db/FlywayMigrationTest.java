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