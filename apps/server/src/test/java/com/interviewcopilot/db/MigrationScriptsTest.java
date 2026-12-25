package com.interviewcopilot.db;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.net.URISyntaxException;
import java.net.URL;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;

/** UT-DB-001：迁移脚本命名、版本顺序与唯一性（V1、V2 递增，无重复版本）。 */
class MigrationScriptsTest {

    private static final Pattern NAME = Pattern.compile("^V(\\d+)__([A-Za-z0-9_]+)\\.sql$");

    @Test
    void migrationFilesFollowNamingAndOrdering() throws Exception {
        List<Path> scripts = migrationScripts();
        assertThat(scripts).as("迁移脚本不应为空").isNotEmpty();

        int lastVersion = 0;
        for (Path script : scripts) {
            String fileName = script.getFileName().toString();
            Matcher matcher = NAME.matcher(fileName);
            assertThat(matcher.matches())
                    .as("迁移文件名必须为 Vn__description.sql：%s", fileName)
                    .isTrue();

            int version = Integer.parseInt(matcher.group(1));
            assertThat(version)
                    .as("版本必须严格递增：%s", fileName)
                    .isGreaterThan(lastVersion);
            lastVersion = version;
        }

        assertThat(scripts).extracting(p -> p.getFileName().toString())
                .contains("V1__init_schema.sql", "V2__seed_providers_and_prompts.sql");
    }

    @Test
    void noDuplicateVersions() throws Exception {
        List<Path> scripts = migrationScripts();
        long distinct = scripts.stream()
                .map(p -> NAME.matcher(p.getFileName().toString()))
                .filter(Matcher::matches)
                .map(m -> m.group(1))
                .distinct()
                .count();
        assertThat(distinct).isEqualTo(scripts.size());
    }

    @Test
    void scriptsAreUtf8Readable() throws Exception {
        for (Path script : migrationScripts()) {
            String content = Files.readString(script, java.nio.charset.StandardCharsets.UTF_8);
            assertThat(content).as("%s 不应为空", script.getFileName()).isNotBlank();
        }
        // V1 建表、V2 种子，分别校验内容特征
        String v1 = Files.readString(
                migrationScripts().stream()
                        .filter(p -> p.getFileName().toString().startsWith("V1__"))
                        .findFirst().orElseThrow(),
                java.nio.charset.StandardCharsets.UTF_8);
        assertThat(v1).contains("CREATE TABLE");

        String v2 = Files.readString(
                migrationScripts().stream()
                        .filter(p -> p.getFileName().toString().startsWith("V2__"))
                        .findFirst().orElseThrow(),
                java.nio.charset.StandardCharsets.UTF_8);
        assertThat(v2).contains("INSERT INTO");
    }

    @Test
    void migrationFilesContainNoNonTransactionalStatements() throws Exception {
        // Flyway 11 + SQLite：同一迁移内不得混用 PRAGMA/ATTACH/VACUUM 等非事务语句，
        // 否则抛 "Detected both transactional and non-transactional statements"。
        for (Path script : migrationScripts()) {
            String content = Files.readString(script, java.nio.charset.StandardCharsets.UTF_8);
            String withoutComments = content.replaceAll("(?m)^\\s*--.*$", "");
            assertThat(withoutComments.toUpperCase())
                    .as("%s 不得包含 PRAGMA/ATTACH/VACUUM/VACUUM 等非事务语句", script.getFileName())
                    .doesNotContain("PRAGMA")
                    .doesNotContain("ATTACH")
                    .doesNotContain("VACUUM");
        }
    }

    private static int versionOf(Path path) {
        String name = path.getFileName().toString();
        try {
            return Integer.parseInt(name.substring(1, name.indexOf("__")));
        } catch (RuntimeException error) {
            return Integer.MAX_VALUE;
        }
    }

    private List<Path> migrationScripts() throws IOException, URISyntaxException {
        URL url = getClass().getResource("/db/migration");
        assertThat(url).as("classpath:/db/migration 应存在").isNotNull();
        Path dir = Paths.get(url.toURI());
        try (Stream<Path> stream = Files.list(dir)) {
            // 按版本号数值排序（而非文件名字符串）：V10 应在 V9 之后、V2 之前不能因字典序提前
            return stream.filter(p -> p.getFileName().toString().endsWith(".sql"))
                    .sorted(java.util.Comparator.comparingInt(MigrationScriptsTest::versionOf))
                    .toList();
        }
    }
}
