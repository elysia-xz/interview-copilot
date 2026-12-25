package com.interviewcopilot.interview;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.util.Map;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataAccessException;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.interviewcopilot.chat.MessageService;

/**
 * IT-INTV-002：面试会话创建/结束、角色映射、1:1 绑定与删除级联（TASK-081）。
 *
 * <p>覆盖两个角色各一轮、留存两态（SAVE 保留 / DISCARD 物理删除）、
 * 角色枚举与检查约束、非法参数与 1:1 唯一性。
 */
@SpringBootTest
@AutoConfigureMockMvc
class InterviewSessionEndpointTest {

    private static final String TOKEN = "test-local-token-0123456789abcdef";
    private static final ObjectMapper MAPPER = new ObjectMapper();

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private MessageService messageService;

    @AfterEach
    void clean() {
        jdbc.update("DELETE FROM answer_evidence");
        jdbc.update("DELETE FROM interview_evaluation");
        jdbc.update("DELETE FROM interview_session");
        jdbc.update("DELETE FROM chat_message");
        jdbc.update("DELETE FROM chat_session");
        jdbc.update("DELETE FROM profile_job_match");
        jdbc.update("DELETE FROM job_requirement");
        jdbc.update("DELETE FROM job_profile");
        jdbc.update("DELETE FROM project_fact_source");
        jdbc.update("DELETE FROM project_fact");
        jdbc.update("DELETE FROM project_experience");
        jdbc.update("DELETE FROM work_experience");
        jdbc.update("DELETE FROM resume_document");
        jdbc.update("DELETE FROM ai_call_log");
    }

    private JsonNode postJson(String path, String body) throws Exception {
        MvcResult result = mockMvc.perform(post(path)
                        .header("X-ICP-Token", TOKEN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isOk())
                .andReturn();
        String response = result.getResponse().getContentAsString(StandardCharsets.UTF_8);
        JsonNode root = MAPPER.readTree(response);
        assertThat(root.path("success").asBoolean()).isTrue();
        return root.path("data");
    }

    private MvcResult postExpect(String path, String body, int expectedStatus) throws Exception {
        return mockMvc.perform(post(path)
                        .header("X-ICP-Token", TOKEN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().is(expectedStatus))
                .andReturn();
    }

    private long insertResume() {
        jdbc.update("""
                INSERT INTO resume_document (title, source_type, content_text)
                VALUES ('面试简历', 'TEXT', '负责 Redis 缓存重构')
                """);
        return jdbc.queryForObject("SELECT id FROM resume_document ORDER BY id DESC LIMIT 1", Long.class);
    }

    private long insertJob() {
        jdbc.update("INSERT INTO job_profile (title, raw_text) VALUES ('面试岗位', 'JD 原文')");
        return jdbc.queryForObject("SELECT id FROM job_profile ORDER BY id DESC LIMIT 1", Long.class);
    }

    private Map<String, Object> interviewRow(long id) {
        return jdbc.queryForMap("SELECT * FROM interview_session WHERE id = ?", id);
    }

    @Test
    void createWithEmptyBodyUsesSafeDefaultsAndBindsOneToOne() throws Exception {
        JsonNode data = postJson("/interview/sessions", "{}");

        long id = data.path("id").asLong();
        long sessionId = data.path("sessionId").asLong();
        assertThat(id).isPositive();
        assertThat(sessionId).isPositive();
        assertThat(data.path("title").asText()).isEqualTo("模拟面试");
        assertThat(data.path("scene").asText()).isEqualTo("MOCK_INTERVIEW");
        assertThat(data.path("promptCode").asText()).isEqualTo("MOCK_INTERVIEWER");
        assertThat(data.path("mode").asText()).isEqualTo("MOCK_INTERVIEW");
        assertThat(data.path("userRole").asText()).isEqualTo("CANDIDATE");
        assertThat(data.path("aiPersona").asText()).isEqualTo("SELF");
        assertThat(data.path("roleLabels").path("user").asText()).isEqualTo("我（候选人）");
        assertThat(data.path("roleLabels").path("assistant").asText()).isEqualTo("AI 面试官");
        assertThat(data.path("transcriptRetention").asText()).isEqualTo("DISCARD");
        assertThat(data.path("voiceEnabled").asBoolean()).isFalse();
        assertThat(data.path("status").asText()).isEqualTo("ACTIVE");
        assertThat(data.path("startedAt").asText()).isNotBlank();
        // 全局 Jackson 配置为 non_null：未结束的 endedAt 不出现（等价于 null）
        assertThat(data.has("endedAt")).isFalse();

        // 1:1 绑定：chat_session 与 interview_session 互相唯一
        assertThat(jdbc.queryForObject(
                "SELECT scene FROM chat_session WHERE id = ?", String.class, sessionId))
                .isEqualTo("MOCK_INTERVIEW");
        assertThat(jdbc.queryForObject(
                "SELECT prompt_code FROM chat_session WHERE id = ?", String.class, sessionId))
                .isEqualTo("MOCK_INTERVIEWER");
        Map<String, Object> row = interviewRow(id);
        assertThat(((Number) row.get("session_id")).longValue()).isEqualTo(sessionId);
        assertThat(row.get("user_role")).isEqualTo("CANDIDATE");
        assertThat(row.get("ai_persona")).isEqualTo("SELF");
        assertThat(row.get("transcript_retention")).isEqualTo("DISCARD");
        assertThat(((Number) row.get("voice_enabled")).intValue()).isZero();
        assertThat(row.get("status")).isEqualTo("ACTIVE");

        // 唯一约束：同一 chat_session 不能再插入第二条 interview_session
        assertThatThrownBy(() -> jdbc.update("""
                INSERT INTO interview_session (session_id, mode, status)
                VALUES (?, 'MOCK_INTERVIEW', 'ACTIVE')
                """, sessionId))
                .isInstanceOf(DataAccessException.class);

        // 候选人一轮：role 语义与 UI 标签（由 userRole 反推）
        messageService.append(sessionId, "user", "面试官您好", "COMPLETED");
        messageService.append(sessionId, "assistant", "请自我介绍", "COMPLETED");
        assertThat(jdbc.queryForList(
                "SELECT role FROM chat_message WHERE session_id = ? ORDER BY seq",
                String.class, sessionId)).containsExactly("user", "assistant");
        assertThat(data.path("roleLabels").path("user").asText()).isEqualTo("我（候选人）");
        assertThat(data.path("roleLabels").path("assistant").asText()).isEqualTo("AI 面试官");
    }

    @Test
    void createInterviewerSessionStoresContextRetentionAndVoice() throws Exception {
        long resumeId = insertResume();
        long jobId = insertJob();
        String body = """
                {"title":"我的模拟面试","mode":"MOCK_INTERVIEW","userRole":"INTERVIEWER",
                 "aiPersona":"SELF","transcriptRetention":"SAVE","voiceEnabled":true,
                 "resumeId":%d,"jobId":%d,"answerMode":"PRINCIPLE",
                 "difficulty":"SENIOR","plannedTurns":3}
                """.formatted(resumeId, jobId);

        JsonNode data = postJson("/interview/sessions", body);
        long id = data.path("id").asLong();
        long sessionId = data.path("sessionId").asLong();

        assertThat(data.path("title").asText()).isEqualTo("我的模拟面试");
        assertThat(data.path("userRole").asText()).isEqualTo("INTERVIEWER");
        assertThat(data.path("aiPersona").asText()).isEqualTo("SELF");
        assertThat(data.path("roleLabels").path("user").asText()).isEqualTo("我（面试官）");
        assertThat(data.path("roleLabels").path("assistant").asText()).isEqualTo("AI（模拟我）");
        assertThat(data.path("transcriptRetention").asText()).isEqualTo("SAVE");
        assertThat(data.path("voiceEnabled").asBoolean()).isTrue();
        assertThat(data.path("resumeId").asLong()).isEqualTo(resumeId);
        assertThat(data.path("jobId").asLong()).isEqualTo(jobId);
        assertThat(data.path("answerMode").asText()).isEqualTo("PRINCIPLE");
        assertThat(data.path("difficulty").asText()).isEqualTo("SENIOR");
        assertThat(data.path("plannedTurns").asInt()).isEqualTo(3);
        assertThat(data.path("scene").asText()).isEqualTo("MOCK_INTERVIEW");
        assertThat(data.path("promptCode").asText()).isEqualTo("QA_DEFAULT");

        Map<String, Object> row = interviewRow(id);
        assertThat(row.get("user_role")).isEqualTo("INTERVIEWER");
        assertThat(row.get("ai_persona")).isEqualTo("SELF");
        assertThat(row.get("transcript_retention")).isEqualTo("SAVE");
        assertThat(((Number) row.get("voice_enabled")).intValue()).isEqualTo(1);
        assertThat(((Number) row.get("resume_id")).longValue()).isEqualTo(resumeId);
        assertThat(((Number) row.get("job_id")).longValue()).isEqualTo(jobId);
        assertThat(row.get("answer_mode")).isEqualTo("PRINCIPLE");

        // 面试官一轮：用户提问、AI 以本人身份回答；role 仍为 user/assistant
        messageService.append(sessionId, "user", "请介绍一下 Redis 缓存的实践", "COMPLETED");
        messageService.append(sessionId, "assistant", "我负责过缓存重构", "COMPLETED");
        assertThat(jdbc.queryForList(
                "SELECT role FROM chat_message WHERE session_id = ? ORDER BY seq",
                String.class, sessionId)).containsExactly("user", "assistant");
    }

    @Test
    void createRejectsIdealPersonaAndInvalidValues() throws Exception {
        String ideal = postExpect("/interview/sessions",
                "{\"aiPersona\":\"IDEAL\"}", 400)
                .getResponse().getContentAsString(StandardCharsets.UTF_8);
        assertThat(ideal).contains("COMMON_VALIDATION_FAILED").contains("SELF").contains("IDEAL");

        assertThat(postExpect("/interview/sessions",
                "{\"userRole\":\"BOTH\"}", 400)
                .getResponse().getContentAsString(StandardCharsets.UTF_8))
                .contains("COMMON_VALIDATION_FAILED");

        assertThat(postExpect("/interview/sessions",
                "{\"transcriptRetention\":\"KEEP\"}", 400)
                .getResponse().getContentAsString(StandardCharsets.UTF_8))
                .contains("COMMON_VALIDATION_FAILED");

        assertThat(postExpect("/interview/sessions",
                "{\"mode\":\"OTHER\"}", 400)
                .getResponse().getContentAsString(StandardCharsets.UTF_8))
                .contains("COMMON_VALIDATION_FAILED");

        assertThat(postExpect("/interview/sessions",
                "{\"difficulty\":\"EXPERT\"}", 400)
                .getResponse().getContentAsString(StandardCharsets.UTF_8))
                .contains("COMMON_VALIDATION_FAILED");

        assertThat(postExpect("/interview/sessions",
                "{\"plannedTurns\":0}", 400)
                .getResponse().getContentAsString(StandardCharsets.UTF_8))
                .contains("COMMON_VALIDATION_FAILED");

        assertThat(postExpect("/interview/sessions",
                "{\"plannedTurns\":101}", 400)
                .getResponse().getContentAsString(StandardCharsets.UTF_8))
                .contains("COMMON_VALIDATION_FAILED");

        assertThat(postExpect("/interview/sessions",
                "{\"sttProviderId\":999999}", 404)
                .getResponse().getContentAsString(StandardCharsets.UTF_8))
                .contains("STT 供应商不存在");

        assertThat(postExpect("/interview/sessions",
                "{\"resumeId\":999999}", 404)
                .getResponse().getContentAsString(StandardCharsets.UTF_8))
                .contains("PROFILE_RESUME_NOT_FOUND");

        assertThat(postExpect("/interview/sessions",
                "{\"jobId\":999999}", 404)
                .getResponse().getContentAsString(StandardCharsets.UTF_8))
                .contains("JOB_NOT_FOUND");

        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM chat_session", Integer.class)).isZero();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM interview_session", Integer.class)).isZero();
    }

    @Test
    void saveRetentionFinishKeepsMessagesAndSecondFinishConflicts() throws Exception {
        JsonNode created = postJson("/interview/sessions",
                "{\"mode\":\"MOCK_INTERVIEW\",\"userRole\":\"CANDIDATE\",\"transcriptRetention\":\"SAVE\"}");
        long id = created.path("id").asLong();
        long sessionId = created.path("sessionId").asLong();
        messageService.append(sessionId, "user", "我负责缓存重构", "COMPLETED");
        messageService.append(sessionId, "assistant", "请说明命中率数据", "COMPLETED");

        JsonNode finished = postJson("/interview/sessions/" + id + "/finish", "{}");
        assertThat(finished.path("id").asLong()).isEqualTo(id);
        assertThat(finished.path("sessionId").asLong()).isEqualTo(sessionId);
        assertThat(finished.path("status").asText()).isEqualTo("FINISHED");
        assertThat(finished.path("transcriptRetention").asText()).isEqualTo("SAVE");
        assertThat(finished.path("transcriptDeleted").asBoolean()).isFalse();
        assertThat(finished.path("endedAt").asText()).isNotBlank();

        Map<String, Object> row = interviewRow(id);
        assertThat(row.get("status")).isEqualTo("FINISHED");
        assertThat(row.get("ended_at")).isNotNull();
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM chat_session WHERE id = ?", Integer.class, sessionId)).isEqualTo(1);
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM chat_message WHERE session_id = ?", Integer.class, sessionId))
                .isEqualTo(2);

        assertThat(postExpect("/interview/sessions/" + id + "/finish", "{}", 409)
                .getResponse().getContentAsString(StandardCharsets.UTF_8))
                .contains("INTERVIEW_SESSION_CLOSED");
    }

    @Test
    void discardRetentionFinishDeletesSessionMessagesAndInterviewRow() throws Exception {
        JsonNode created = postJson("/interview/sessions", "{}");
        long id = created.path("id").asLong();
        long sessionId = created.path("sessionId").asLong();
        messageService.append(sessionId, "user", "临时内容", "COMPLETED");
        messageService.append(sessionId, "assistant", "临时回答", "COMPLETED");

        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM chat_message WHERE session_id = ?", Integer.class, sessionId))
                .isEqualTo(2);

        JsonNode finished = postJson("/interview/sessions/" + id + "/finish", "{}");
        assertThat(finished.path("status").asText()).isEqualTo("FINISHED");
        assertThat(finished.path("transcriptRetention").asText()).isEqualTo("DISCARD");
        assertThat(finished.path("transcriptDeleted").asBoolean()).isTrue();
        assertThat(finished.path("endedAt").asText()).isNotBlank();

        // DISCARD：chat_session / chat_message / interview_session 均无残留
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM chat_session WHERE id = ?", Integer.class, sessionId)).isZero();
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM chat_message WHERE session_id = ?", Integer.class, sessionId)).isZero();
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM interview_session WHERE id = ?", Integer.class, id)).isZero();

        // 再次结束 → 会话已不存在
        assertThat(postExpect("/interview/sessions/" + id + "/finish", "{}", 404)
                .getResponse().getContentAsString(StandardCharsets.UTF_8))
                .contains("COMMON_NOT_FOUND");
    }

    @Test
    void deletingChatSessionCascadesInterviewRowAndMessages() throws Exception {
        JsonNode created = postJson("/interview/sessions", "{}");
        long id = created.path("id").asLong();
        long sessionId = created.path("sessionId").asLong();
        messageService.append(sessionId, "user", "内容", "COMPLETED");

        mockMvc.perform(delete("/chat/sessions/" + sessionId)
                        .header("X-ICP-Token", TOKEN))
                .andExpect(status().isOk());

        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM interview_session WHERE id = ?", Integer.class, id)).isZero();
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM chat_message WHERE session_id = ?", Integer.class, sessionId)).isZero();
    }

    @Test
    void deletingResumeOrJobSetsInterviewReferencesNull() throws Exception {
        long resumeId = insertResume();
        long jobId = insertJob();
        JsonNode created = postJson("/interview/sessions",
                "{\"resumeId\":" + resumeId + ",\"jobId\":" + jobId + "}");
        long id = created.path("id").asLong();

        jdbc.update("DELETE FROM resume_document WHERE id = ?", resumeId);
        Map<String, Object> afterResume = interviewRow(id);
        assertThat(afterResume.get("resume_id")).isNull();
        assertThat(((Number) afterResume.get("job_id")).longValue()).isEqualTo(jobId);

        jdbc.update("DELETE FROM job_profile WHERE id = ?", jobId);
        Map<String, Object> afterJob = interviewRow(id);
        assertThat(afterJob.get("job_id")).isNull();
        assertThat(afterJob.get("status")).isEqualTo("ACTIVE");
    }

    @Test
    void finishNonExistentSessionReturnsNotFound() throws Exception {
        assertThat(postExpect("/interview/sessions/999999/finish", "{}", 404)
                .getResponse().getContentAsString(StandardCharsets.UTF_8))
                .contains("COMMON_NOT_FOUND");
    }

    @Test
    void getSessionReturnsRoleLabelsRetentionAndReflectsFinish() throws Exception {
        JsonNode created = postJson("/interview/sessions",
                "{\"userRole\":\"INTERVIEWER\",\"transcriptRetention\":\"SAVE\",\"plannedTurns\":3}");
        long id = created.path("id").asLong();

        mockMvc.perform(get("/interview/sessions/" + id).header("X-ICP-Token", TOKEN))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.id").value(id))
                .andExpect(jsonPath("$.data.userRole").value("INTERVIEWER"))
                .andExpect(jsonPath("$.data.roleLabels.user").value("我（面试官）"))
                .andExpect(jsonPath("$.data.roleLabels.assistant").value("AI（模拟我）"))
                .andExpect(jsonPath("$.data.transcriptRetention").value("SAVE"))
                .andExpect(jsonPath("$.data.plannedTurns").value(3))
                .andExpect(jsonPath("$.data.status").value("ACTIVE"))
                .andExpect(jsonPath("$.data.scene").value("MOCK_INTERVIEW"));

        postJson("/interview/sessions/" + id + "/finish", "{}");

        mockMvc.perform(get("/interview/sessions/" + id).header("X-ICP-Token", TOKEN))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("FINISHED"))
                .andExpect(jsonPath("$.data.endedAt").isNotEmpty());

        mockMvc.perform(get("/interview/sessions/999999").header("X-ICP-Token", TOKEN))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.code").value("COMMON_NOT_FOUND"));
    }
}
