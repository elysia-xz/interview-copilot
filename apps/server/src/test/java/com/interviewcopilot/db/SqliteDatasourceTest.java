package com.interviewcopilot.db;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import com.interviewcopilot.chat.entity.ChatMessage;
import com.interviewcopilot.chat.entity.ChatSession;
import com.interviewcopilot.chat.repository.ChatMessageMapper;
import com.interviewcopilot.chat.repository.ChatSessionMapper;
import com.interviewcopilot.provider.repository.AiModelMapper;
import com.interviewcopilot.provider.repository.AiProviderMapper;
import com.interviewcopilot.prompt.repository.PromptTemplateMapper;
import com.interviewcopilot.setting.repository.AppSettingMapper;
import com.zaxxer.hikari.HikariDataSource;

/**
 * IT-DB-004/005：SQLite PRAGMA、Hikari 池参数、Mapper 冒烟与外键级联。
 *
 * <p>使用独立临时数据目录，避免污染开发库。
 */
@SpringBootTest
class SqliteDatasourceTest {

    private static final Path TEMP_DIR;

    static {
        try {
            TEMP_DIR = Files.createTempDirectory("icp-sqlite-it-");
            Files.createDirectories(TEMP_DIR.resolve("data"));
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    @DynamicPropertySource
    static void props(DynamicPropertyRegistry registry) {
        registry.add("app.data-dir", TEMP_DIR::toString);
    }

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private HikariDataSource dataSource;

    @Autowired
    private AppSettingMapper appSettingMapper;

    @Autowired
    private AiProviderMapper aiProviderMapper;

    @Autowired
    private AiModelMapper aiModelMapper;

    @Autowired
    private PromptTemplateMapper promptTemplateMapper;

    @Autowired
    private ChatSessionMapper chatSessionMapper;

    @Autowired
    private ChatMessageMapper chatMessageMapper;

    @Test
    void sqlitePragmasAreApplied() {
        assertThat(jdbc.queryForObject("PRAGMA journal_mode", String.class)).isEqualToIgnoringCase("wal");
        assertThat(jdbc.queryForObject("PRAGMA busy_timeout", Integer.class)).isEqualTo(5000);
        assertThat(jdbc.queryForObject("PRAGMA synchronous", Integer.class)).isEqualTo(1); // NORMAL
        assertThat(jdbc.queryForObject("PRAGMA foreign_keys", Integer.class)).isEqualTo(1);
    }

    @Test
    void hikariPoolIsSingleConnection() {
        assertThat(dataSource.getMaximumPoolSize()).isEqualTo(1);
        assertThat(dataSource.getMinimumIdle()).isEqualTo(1);
    }

    @Test
    void databaseFileLivesUnderConfiguredDataDirWithWalSidecar() {
        Path dbFile = TEMP_DIR.resolve("data").resolve("interview-copilot.db");
        assertThat(Files.exists(dbFile)).as("数据库文件应位于 %s", dbFile).isTrue();
        // WAL 模式会生成 -wal / -shm 伴生文件（可能延迟创建/合并，存在其一即可）
        Path wal = dbFile.resolveSibling("interview-copilot.db-wal");
        Path shm = dbFile.resolveSibling("interview-copilot.db-shm");
        assertThat(Files.exists(wal) || Files.exists(shm))
                .as("WAL 伴生文件应存在：%s / %s", wal, shm)
                .isTrue();
    }

    @Test
    void seedDataIsQueryableThroughMappers() {
        assertThat(appSettingMapper.count()).isEqualTo(13);
        assertThat(appSettingMapper.findByKey("app.theme").getSettingValue()).isEqualTo("system");
        assertThat(appSettingMapper.listAll()).hasSize(13);

        assertThat(aiProviderMapper.count()).isEqualTo(5);
        assertThat(aiProviderMapper.listBuiltin()).hasSize(5);
        assertThat(aiProviderMapper.findByCode("deepseek").getProtocol()).isEqualTo("OPENAI_COMPATIBLE");
        assertThat(aiProviderMapper.findById(aiProviderMapper.findByCode("openai").getId()).getName())
                .isEqualTo("OpenAI");

        // V0.1 的 3 个 + V0.2 TASK-067 的 RESUME_PARSE + TASK-071 的 JD_PARSE + TASK-077 的 QA_EVIDENCE = 6
        assertThat(promptTemplateMapper.count()).isEqualTo(6);
        assertThat(promptTemplateMapper.findByCode("QA_DEFAULT").getScene()).isEqualTo("QA");
        assertThat(promptTemplateMapper.listAll()).hasSize(6);
        assertThat(promptTemplateMapper.findByCode("RESUME_PARSE")).isNotNull();
        assertThat(promptTemplateMapper.findByCode("JD_PARSE")).isNotNull();
        assertThat(promptTemplateMapper.findByCode("QA_EVIDENCE")).isNotNull();

        // 种子未含模型，计数应为 0
        assertThat(aiModelMapper.count()).isZero();
    }

    @Test
    void sessionAndMessageCrudWorks() {
        ChatSession session = new ChatSession();
        session.setTitle("Mapper 冒烟");
        session.setScene("QA");
        assertThat(chatSessionMapper.insert(session)).isEqualTo(1);
        assertThat(session.getId()).as("插入后应回填主键").isNotNull();

        ChatMessage first = message(session.getId(), 1, "user", "你好");
        ChatMessage second = message(session.getId(), 2, "assistant", "你好，请介绍下 JVM");
        assertThat(chatMessageMapper.insert(first)).isEqualTo(1);
        assertThat(chatMessageMapper.insert(second)).isEqualTo(1);
        assertThat(first.getId()).isNotNull();

        assertThat(chatSessionMapper.findById(session.getId()).getTitle()).isEqualTo("Mapper 冒烟");
        assertThat(chatMessageMapper.countBySessionId(session.getId())).isEqualTo(2);
        assertThat(chatMessageMapper.listBySessionId(session.getId())).hasSize(2);
        assertThat(chatMessageMapper.listAfterSeq(session.getId(), 1)).hasSize(1);

        assertThat(chatSessionMapper.updateTitle(session.getId(), "改名后")).isEqualTo(1);
        assertThat(chatSessionMapper.findById(session.getId()).getTitle()).isEqualTo("改名后");

        assertThat(chatSessionMapper.countByArchived(0)).isGreaterThanOrEqualTo(1);
        List<ChatSession> page = chatSessionMapper.page(0, 0, 10);
        assertThat(page).isNotEmpty();
    }

    @Test
    void deletingSessionCascadesMessages() {
        ChatSession session = new ChatSession();
        session.setTitle("级联验证");
        session.setScene("QA");
        chatSessionMapper.insert(session);
        chatMessageMapper.insert(message(session.getId(), 1, "user", "a"));
        chatMessageMapper.insert(message(session.getId(), 2, "assistant", "b"));

        assertThat(chatMessageMapper.countBySessionId(session.getId())).isEqualTo(2);
        assertThat(chatSessionMapper.deleteById(session.getId())).isEqualTo(1);
        assertThat(chatMessageMapper.countBySessionId(session.getId()))
                .as("外键 ON DELETE CASCADE 应删除消息")
                .isZero();
    }

    private static ChatMessage message(long sessionId, int seq, String role, String content) {
        ChatMessage m = new ChatMessage();
        m.setSessionId(sessionId);
        m.setSeq(seq);
        m.setRole(role);
        m.setContent(content);
        m.setStatus("COMPLETED");
        return m;
    }
}
