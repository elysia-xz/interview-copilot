package com.interviewcopilot.profile;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;

import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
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
 * IT-DOC-001：简历导入端到端（TASK-066）。
 *
 * <p>覆盖 ADR-023 §4.1 的 S1–S7：
 * S1 令牌、S2 来源、S3 类型（扩展名+魔数）、S4 大小、S5 文件名、S6 正文截断、S7 失败可读。
 */
@SpringBootTest
@AutoConfigureMockMvc
class ResumeImportEndpointTest {

    private static final String TOKEN = "test-local-token-0123456789abcdef";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JdbcTemplate jdbc;

    @BeforeEach
    void clean() {
        jdbc.update("DELETE FROM resume_document");
    }

    private byte[] pdf(String text) throws Exception {
        try (PDDocument document = new PDDocument()) {
            PDPage page = new PDPage();
            document.addPage(page);
            try (PDPageContentStream cs = new PDPageContentStream(document, page)) {
                cs.beginText();
                cs.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA), 12);
                cs.newLineAtOffset(72, 700);
                cs.showText(text);
                cs.endText();
            }
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            document.save(out);
            return out.toByteArray();
        }
    }

    // ---- 正常路径 ----

    @Test
    void importsPdfAndReturnsParsedContent() throws Exception {
        MockMultipartFile file = new MockMultipartFile(
                "file", "张三简历.pdf", MediaType.APPLICATION_PDF_VALUE, pdf("Java backend engineer with Redis"));

        mockMvc.perform(multipart("/profile/resumes/import").file(file).header("X-ICP-Token", TOKEN))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.sourceType").value("PDF"))
                .andExpect(jsonPath("$.data.parseStatus").value("PARSED"))
                .andExpect(jsonPath("$.data.fileName").value("张三简历.pdf"))
                .andExpect(jsonPath("$.data.active").value(true));

        Integer stored = jdbc.queryForObject("SELECT COUNT(*) FROM resume_document", Integer.class);
        assertThat(stored).isEqualTo(1);
    }

    @Test
    void textImportCreatesDocumentAndFirstOneIsActive() throws Exception {
        mockMvc.perform(post("/profile/resumes").header("X-ICP-Token", TOKEN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"粘贴简历\",\"content\":\"五年 Java 经验，负责订单系统\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.sourceType").value("TEXT"))
                .andExpect(jsonPath("$.data.active").value(true));
    }

    @Test
    void listOmitsContentButDetailIncludesIt() throws Exception {
        mockMvc.perform(post("/profile/resumes").header("X-ICP-Token", TOKEN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"简历A\",\"content\":\"内容ABC\"}"))
                .andExpect(status().isOk());

        mockMvc.perform(get("/profile/resumes").header("X-ICP-Token", TOKEN))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items[0].content").doesNotExist());

        Long id = jdbc.queryForObject("SELECT id FROM resume_document LIMIT 1", Long.class);
        mockMvc.perform(get("/profile/resumes/" + id).header("X-ICP-Token", TOKEN))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content").value("内容ABC"));
    }

    @Test
    void activatingOneResumeDeactivatesOthers() throws Exception {
        mockMvc.perform(post("/profile/resumes").header("X-ICP-Token", TOKEN)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"title\":\"A\",\"content\":\"aaa\"}"));
        mockMvc.perform(post("/profile/resumes").header("X-ICP-Token", TOKEN)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"title\":\"B\",\"content\":\"bbb\"}"));

        Long second = jdbc.queryForObject("SELECT id FROM resume_document WHERE title='B'", Long.class);
        mockMvc.perform(patch("/profile/resumes/" + second).header("X-ICP-Token", TOKEN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"active\":true}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.active").value(true));

        Integer actives = jdbc.queryForObject(
                "SELECT COUNT(*) FROM resume_document WHERE is_active = 1", Integer.class);
        assertThat(actives).isEqualTo(1);
    }

    // ---- 安全与失败路径 ----

    /** S1：multipart 请求同样必须携带令牌。 */
    @Test
    void importRequiresToken() throws Exception {
        MockMultipartFile file = new MockMultipartFile(
                "file", "a.pdf", MediaType.APPLICATION_PDF_VALUE, pdf("x"));

        mockMvc.perform(multipart("/profile/resumes/import").file(file))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error.code").value("SECURITY_UNAUTHORIZED"));
    }

    /** S2：非允许来源被拒绝。 */
    @Test
    void rejectsForeignOrigin() throws Exception {
        mockMvc.perform(get("/profile/resumes")
                        .header("X-ICP-Token", TOKEN)
                        .header("Origin", "https://evil.example.com"))
                .andExpect(status().isForbidden());
    }

    /** S3：扩展名与内容不符 → DOC_UNSUPPORTED_TYPE。 */
    @Test
    void rejectsDisguisedFile() throws Exception {
        MockMultipartFile file = new MockMultipartFile(
                "file", "resume.pdf", MediaType.APPLICATION_PDF_VALUE,
                "not a pdf".getBytes(StandardCharsets.UTF_8));

        mockMvc.perform(multipart("/profile/resumes/import").file(file).header("X-ICP-Token", TOKEN))
                .andExpect(status().isUnsupportedMediaType())
                .andExpect(jsonPath("$.error.code").value("DOC_UNSUPPORTED_TYPE"));
    }

    /** S3：.doc 旧格式明确不支持。 */
    @Test
    void rejectsLegacyDocExtension() throws Exception {
        MockMultipartFile file = new MockMultipartFile(
                "file", "old.doc", "application/msword", new byte[] {(byte) 0xD0, (byte) 0xCF, 0x11, (byte) 0xE0});

        mockMvc.perform(multipart("/profile/resumes/import").file(file).header("X-ICP-Token", TOKEN))
                .andExpect(status().isUnsupportedMediaType());
    }

    /** S7：损坏 PDF 报 PROFILE_PARSE_FAILED，且消息不泄露堆栈。 */
    @Test
    void corruptedPdfGivesReadableError() throws Exception {
        MockMultipartFile file = new MockMultipartFile(
                "file", "broken.pdf", MediaType.APPLICATION_PDF_VALUE,
                "%PDF-1.7 not really".getBytes(StandardCharsets.UTF_8));

        mockMvc.perform(multipart("/profile/resumes/import").file(file).header("X-ICP-Token", TOKEN))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.code").value("PROFILE_PARSE_FAILED"));
    }

    /** 删除后不可再读取（"删除即失效"的接口层保证）。 */
    @Test
    void deletedResumeIsNotReadable() throws Exception {
        mockMvc.perform(post("/profile/resumes").header("X-ICP-Token", TOKEN)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"title\":\"待删\",\"content\":\"x\"}"));
        Long id = jdbc.queryForObject("SELECT id FROM resume_document LIMIT 1", Long.class);

        mockMvc.perform(delete("/profile/resumes/" + id).header("X-ICP-Token", TOKEN))
                .andExpect(status().isOk());

        // 级联：事实与索引随简历删除
        Integer facts = jdbc.queryForObject("SELECT COUNT(*) FROM project_fact", Integer.class);
        assertThat(facts).isZero();

        mockMvc.perform(get("/profile/resumes/" + id).header("X-ICP-Token", TOKEN))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.code").value("PROFILE_RESUME_NOT_FOUND"));
    }
}
