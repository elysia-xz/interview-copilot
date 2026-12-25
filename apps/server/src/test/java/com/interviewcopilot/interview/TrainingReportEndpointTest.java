package com.interviewcopilot.interview;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * IT-INTV-005：训练报告与建议（TASK-089）。
 *
 * <p>覆盖：空场次/有回答未评价的明确提示、盲区仅来自实际低分并带原话、缺口来自拒评/未覆盖、
 * 建议具体到主题且有顺序、下一轮主题按岗位要求排序、无低分不虚构盲区、两角色 user_role 快照、404。
 */
@SpringBootTest
@AutoConfigureMockMvc
class TrainingReportEndpointTest {

    private static final String TOKEN = "test-local-token-0123456789abcdef";
    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final String GOOD_ANSWER =
            "我负责 Redis 缓存重构，因为要解决缓存击穿，所以采用互斥重建方案并权衡了性能取舍，命中率提升 30%，最终上线。";
    private static final String WEAK_ANSWER = "我负责项目，使用 Redis";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JdbcTemplate jdbc;

    @AfterEach
    void clean() {
        jdbc.update("DELETE FROM interview_evaluation");
        jdbc.update("DELETE FROM interview_session");
        jdbc.update("DELETE FROM chat_message");
        jdbc.update("DELETE FROM chat_session");
        jdbc.update("DELETE FROM job_requirement");
        jdbc.update("DELETE FROM job_profile");
    }

    private long createInterview(String userRole, Long jobId) {
        jdbc.update("INSERT INTO chat_session (title, scene) VALUES ('报告测试', 'MOCK_INTERVIEW')");
        long chatId = jdbc.queryForObject(
                "SELECT id FROM chat_session ORDER BY id DESC LIMIT 1", Long.class);
        jdbc.update("""
                INSERT INTO interview_session
                    (session_id, job_id, mode, status, user_role, ai_persona, transcript_retention, voice_enabled)
                VALUES (?, ?, 'MOCK_INTERVIEW', 'FINISHED', ?, 'SELF', 'SAVE', 0)
                """, chatId, jobId, userRole);
        return jdbc.queryForObject("SELECT id FROM interview_session ORDER BY id DESC LIMIT 1", Long.class);
    }

    private long createJobWithRequirements() {
        jdbc.update("INSERT INTO job_profile (title, raw_text) VALUES ('报告岗位', 'JD')");
        long jobId = jdbc.queryForObject("SELECT id FROM job_profile ORDER BY id DESC LIMIT 1", Long.class);
        jdbc.update("""
                INSERT INTO job_requirement (job_id, category, skill, confirm_status, sort_order)
                VALUES (?, 'MUST', 'Redis', 'CONFIRMED', 0)
                """, jobId);
        jdbc.update("""
                INSERT INTO job_requirement (job_id, category, skill, confirm_status, sort_order)
                VALUES (?, 'NICE', 'Kafka', 'CONFIRMED', 1)
                """, jobId);
        return jobId;
    }

    private void addMessage(long interviewId, String role, String content) {
        long chatId = jdbc.queryForObject(
                "SELECT session_id FROM interview_session WHERE id = ?", Long.class, interviewId);
        int nextSeq = jdbc.queryForObject(
                "SELECT COALESCE(MAX(seq), 0) + 1 FROM chat_message WHERE session_id = ?",
                Integer.class, chatId);
        jdbc.update("""
                INSERT INTO chat_message (session_id, seq, role, content, status)
                VALUES (?, ?, ?, ?, 'COMPLETED')
                """, chatId, nextSeq, role, content);
    }

    private void evaluate(long interviewId) throws Exception {
        mockMvc.perform(post("/interview/sessions/" + interviewId + "/evaluations")
                        .header("X-ICP-Token", TOKEN))
                .andExpect(status().isOk());
    }

    private JsonNode report(long interviewId) throws Exception {
        MvcResult result = mockMvc.perform(get("/interview/sessions/" + interviewId + "/report")
                        .header("X-ICP-Token", TOKEN))
                .andExpect(status().isOk())
                .andReturn();
        return MAPPER.readTree(result.getResponse().getContentAsString(StandardCharsets.UTF_8))
                .path("data");
    }

    @Test
    void emptySessionReturnsExplicitEmptyReportWithoutFabrication() throws Exception {
        long id = createInterview("CANDIDATE", null);

        JsonNode data = report(id);
        assertThat(data.path("empty").asBoolean()).isTrue();
        assertThat(data.path("evaluatedTurns").asInt()).isZero();
        assertThat(data.path("evaluations")).isEmpty();
        assertThat(data.path("blindSpots")).isEmpty();
        assertThat(data.path("gaps")).isEmpty();
        assertThat(data.path("suggestions")).isEmpty();
        assertThat(data.path("nextRound")).isEmpty();
        assertThat(data.path("notice").asText()).contains("还没有可评价的回答");
        assertThat(data.path("userRole").asText()).isEqualTo("CANDIDATE");
    }

    @Test
    void answeredButNotEvaluatedIsNotFabricatedAsReport() throws Exception {
        long id = createInterview("CANDIDATE", null);
        addMessage(id, "user", GOOD_ANSWER);

        JsonNode data = report(id);
        assertThat(data.path("empty").asBoolean()).isTrue();
        assertThat(data.path("evaluatedTurns").asInt()).isZero();
        assertThat(data.path("blindSpots")).isEmpty();
        assertThat(data.path("suggestions")).isEmpty();
        assertThat(data.path("notice").asText()).contains("尚未生成评价");
    }

    @Test
    void lowScoresProduceEvidenceBackedBlindSpotsGapsAndOrderedConcreteSuggestions() throws Exception {
        long jobId = createJobWithRequirements();
        long id = createInterview("CANDIDATE", jobId);
        addMessage(id, "assistant", "请介绍你的项目");
        addMessage(id, "user", WEAK_ANSWER);
        evaluate(id);
        addMessage(id, "assistant", "请继续说明");
        addMessage(id, "user", "不知道");
        evaluate(id);

        JsonNode data = report(id);
        assertThat(data.path("empty").asBoolean()).isFalse();
        assertThat(data.path("evaluatedTurns").asInt()).isEqualTo(2);
        assertThat(data.path("evaluations")).hasSize(2);
        assertThat(data.path("notice").asText()).contains("不虚构趋势").contains("不计算总分");
        assertThat(data.toString()).doesNotContain("totalScore").doesNotContain("percent").doesNotContain("trend");

        JsonNode blindSpots = data.path("blindSpots");
        assertThat(blindSpots.size()).isGreaterThanOrEqualTo(1);
        boolean foundProjectWeak = false;
        for (JsonNode spot : blindSpots) {
            assertThat(spot.path("score").asInt()).isBetween(1, 2);
            assertThat(spot.path("evidence").asText()).isNotBlank();
            assertThat(spot.path("reason").asText()).isNotBlank();
            if ("项目行动与结果表达".equals(spot.path("topic").asText())) {
                foundProjectWeak = true;
                assertThat(WEAK_ANSWER).contains(spot.path("evidence").asText());
            }
        }
        assertThat(foundProjectWeak).isTrue();

        JsonNode gaps = data.path("gaps");
        assertThat(gaps.size()).isGreaterThanOrEqualTo(1);
        assertThat(gaps.toString()).contains("回答依据");

        JsonNode suggestions = data.path("suggestions");
        assertThat(suggestions.size()).isGreaterThanOrEqualTo(1);
        for (int i = 0; i < suggestions.size(); i++) {
            assertThat(suggestions.get(i).path("order").asInt()).isEqualTo(i + 1);
            assertThat(suggestions.get(i).path("topic").asText()).isNotBlank();
            assertThat(suggestions.get(i).path("action").asText()).isNotBlank();
            assertThat(suggestions.get(i).path("reason").asText()).isNotBlank();
        }

        JsonNode nextRound = data.path("nextRound");
        assertThat(nextRound.size()).isGreaterThanOrEqualTo(2);
        assertThat(nextRound.get(0).path("topic").asText()).isEqualTo("Redis");
        assertThat(nextRound.get(1).path("topic").asText()).isEqualTo("Kafka");
        assertThat(nextRound.get(0).path("order").asInt()).isEqualTo(1);
    }

    @Test
    void goodAnswerDoesNotFabricateBlindSpotsAndStillGivesNextRoundTopics() throws Exception {
        long jobId = createJobWithRequirements();
        long id = createInterview("CANDIDATE", jobId);
        addMessage(id, "user", GOOD_ANSWER);
        evaluate(id);

        JsonNode data = report(id);
        assertThat(data.path("evaluatedTurns").asInt()).isEqualTo(1);
        assertThat(data.path("blindSpots")).isEmpty();
        assertThat(data.path("gaps")).isEmpty();
        assertThat(data.path("suggestions").size()).isGreaterThanOrEqualTo(1);
        assertThat(data.path("suggestions").get(0).path("topic").asText()).isNotBlank();
        assertThat(data.path("nextRound").get(0).path("topic").asText()).isEqualTo("Redis");
        // 引用的原话来自实际回答
        JsonNode dims = data.path("evaluations").get(0).path("dimensions");
        for (JsonNode dim : dims) {
            if (dim.path("score").isNumber()) {
                assertThat(GOOD_ANSWER).contains(dim.path("quote").asText());
            }
        }
    }

    @Test
    void interviewerRoleReportCarriesUserRoleSnapshotAndUsesAssistantAnswer() throws Exception {
        long id = createInterview("INTERVIEWER", null);
        addMessage(id, "user", "请介绍 Redis 缓存实践");
        addMessage(id, "assistant", GOOD_ANSWER);
        evaluate(id);

        JsonNode data = report(id);
        assertThat(data.path("userRole").asText()).isEqualTo("INTERVIEWER");
        assertThat(data.path("empty").asBoolean()).isFalse();
        assertThat(data.path("evaluatedTurns").asInt()).isEqualTo(1);
        assertThat(data.path("nextRound").size()).isGreaterThanOrEqualTo(1);
        assertThat(data.path("notice").asText()).contains("不虚构趋势");
    }

    @Test
    void missingInterviewReturns404() throws Exception {
        mockMvc.perform(get("/interview/sessions/999999/report").header("X-ICP-Token", TOKEN))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.code").value("COMMON_NOT_FOUND"));
    }
}
