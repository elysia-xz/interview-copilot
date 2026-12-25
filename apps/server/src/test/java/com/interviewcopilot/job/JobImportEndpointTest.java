package com.interviewcopilot.job;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;

/**
 * IT-JOB-006：JD 文件导入（TASK-072）。
 *
 * <p>复用 TASK-066 的安全前置校验：令牌、大小、扩展名+魔数、可读失败原因；
 * 导入只创建岗位档案（`parse_status=PENDING`），不写个人资料表。
 */
@SpringBootTest
@AutoConfigureMockMvc
class JobImportEndpointTest {

    private static final String TOKEN = "test-local-token-0123456789abcdef";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JdbcTemplate jdbc;

    @BeforeEach
    void clean() {
        jdbc.update("DELETE FROM job_requirement");
        jdbc.update("DELETE FROM job_profile");
    }

    @Test
    void importsTxtJdAndCreatesPendingJob() throws Exception {
        MockMultipartFile file = new MockMultipartFile(
                "file", "Java后端JD.txt", MediaType.TEXT_PLAIN_VALUE,
                "岗位要求：精通 Java；熟悉 Kafka 优先".getBytes(StandardCharsets.UTF_8));

        mockMvc.perform(multipart("/jobs/import").file(file).header("X-ICP-Token", TOKEN))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.job.title").value("Java后端JD"))
                .andExpect(jsonPath("$.data.job.rawText").value("岗位要求：精通 Java；熟悉 Kafka 优先"))
                .andExpect(jsonPath("$.data.job.parseStatus").value("PENDING"))
                .andExpect(jsonPath("$.data.job.active").value(true))
                .andExpect(jsonPath("$.data.requirements.length()").value(0));

        Integer jobs = jdbc.queryForObject("SELECT COUNT(*) FROM job_profile", Integer.class);
        assertThat(jobs).isEqualTo(1);
    }

    @Test
    void importRequiresToken() throws Exception {
        MockMultipartFile file = new MockMultipartFile(
                "file", "jd.txt", MediaType.TEXT_PLAIN_VALUE, "Java".getBytes(StandardCharsets.UTF_8));

        mockMvc.perform(multipart("/jobs/import").file(file))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error.code").value("SECURITY_UNAUTHORIZED"));
    }

    @Test
    void rejectsDisguisedFile() throws Exception {
        MockMultipartFile file = new MockMultipartFile(
                "file", "jd.pdf", MediaType.APPLICATION_PDF_VALUE,
                "not a pdf".getBytes(StandardCharsets.UTF_8));

        mockMvc.perform(multipart("/jobs/import").file(file).header("X-ICP-Token", TOKEN))
                .andExpect(status().isUnsupportedMediaType())
                .andExpect(jsonPath("$.error.code").value("DOC_UNSUPPORTED_TYPE"));

        Integer jobs = jdbc.queryForObject("SELECT COUNT(*) FROM job_profile", Integer.class);
        assertThat(jobs).isZero();
    }

    @Test
    void rejectsOversizedFile() throws Exception {
        byte[] content = new byte[5 * 1024 * 1024 + 1];
        MockMultipartFile file = new MockMultipartFile(
                "file", "jd.txt", MediaType.TEXT_PLAIN_VALUE, content);

        mockMvc.perform(multipart("/jobs/import").file(file).header("X-ICP-Token", TOKEN))
                .andExpect(status().isPayloadTooLarge())
                .andExpect(jsonPath("$.error.code").value("DOC_TOO_LARGE"));

        Integer jobs = jdbc.queryForObject("SELECT COUNT(*) FROM job_profile", Integer.class);
        assertThat(jobs).isZero();
    }

    @Test
    void importingJdDoesNotTouchProfileTables() throws Exception {
        jdbc.update("DELETE FROM resume_document");
        jdbc.update("INSERT INTO resume_document (title, source_type, content_text) "
                + "VALUES ('既有简历','TEXT','RESUME-SECRET-IMPORT')");
        Integer resumesBefore = jdbc.queryForObject("SELECT COUNT(*) FROM resume_document", Integer.class);
        Integer factsBefore = jdbc.queryForObject("SELECT COUNT(*) FROM project_fact", Integer.class);

        MockMultipartFile file = new MockMultipartFile(
                "file", "jd.txt", MediaType.TEXT_PLAIN_VALUE,
                "岗位要求：Java".getBytes(StandardCharsets.UTF_8));
        mockMvc.perform(multipart("/jobs/import").file(file).header("X-ICP-Token", TOKEN))
                .andExpect(status().isOk());

        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM resume_document", Integer.class))
                .isEqualTo(resumesBefore);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM project_fact", Integer.class))
                .isEqualTo(factsBefore);
    }
}
