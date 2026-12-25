package com.interviewcopilot.interview;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * IT-INTV-003：面试计划 + 动态追问（TASK-082）。
 *
 * <p>覆盖：计划优先 MUST/不机械按分类；追问 ≤3 且不重复；含糊→追问；与已确认事实矛盾→纠偏；
 * 清晰回答推进；计划耗尽 FINISHED；无上下文降级计划；角色/状态/顺序守卫；计划生成不持久化匹配。
 */
@SpringBootTest
@AutoConfigureMockMvc
class InterviewDialogEndpointTest {

    private static final String TOKEN = "test-local-token-0123456789abcdef";
    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final String VAGUE_ANSWER = "还行吧，大概了解";
    private static final String DETAILED_ANSWER =
            "我负责 Redis 缓存重构和 Kafka 消息队列改造，使用分布式锁与消费组优化，"
                    + "解决了缓存击穿和订单积压问题，并权衡了性能与一致性。";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JdbcTemplate jdbc;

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

    // ---------- helpers ----------

    private JsonNode postJson(String path, String body) throws Exception {
        MvcResult result = mockMvc.perform(post(path)
                        .header("X-ICP-Token", TOKEN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode root = MAPPER.readTree(result.getResponse().getContentAsString(StandardCharsets.UTF_8));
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

    private JsonNode next(long id, int expectedStatus) throws Exception {
        return postJson("/interview/sessions/" + id + "/next", "{}");
    }

    private JsonNode answer(long id, String text) throws Exception {
        return postJson("/interview/sessions/" + id + "/answers",
                MAPPER.writeValueAsString(Map.of("answer", text)));
    }

    private long insertResume() {
        jdbc.update("""
                INSERT INTO resume_document (title, source_type, content_text)
                VALUES ('面试计划简历', 'TEXT', '负责 Redis 缓存重构，熟悉 Kafka')
                """);
        return jdbc.queryForObject("SELECT id FROM resume_document ORDER BY id DESC LIMIT 1", Long.class);
    }

    private long insertFact(long resumeId, String category, String content, String techTerms) {
        jdbc.update("""
                INSERT INTO project_fact
                    (resume_id, category, content, tech_terms, source_type, confirm_status)
                VALUES (?, ?, ?, ?, 'USER_CONFIRMED', 'CONFIRMED')
                """, resumeId, category, content, techTerms);
        return jdbc.queryForObject(
                "SELECT id FROM project_fact WHERE resume_id = ? AND content = ?",
                Long.class, resumeId, content);
    }

    private long insertJob(String title) {
        jdbc.update("INSERT INTO job_profile (title, raw_text) VALUES (?, '岗位要求')", title);
        return jdbc.queryForObject("SELECT id FROM job_profile ORDER BY id DESC LIMIT 1", Long.class);
    }

    private long insertRequirement(long jobId, String category, String skill, int sortOrder) {
        jdbc.update("""
                INSERT INTO job_requirement (job_id, category, skill, confirm_status, sort_order)
                VALUES (?, ?, ?, 'CONFIRMED', ?)
                """, jobId, category, skill, sortOrder);
        return jdbc.queryForObject("SELECT id FROM job_requirement ORDER BY id DESC LIMIT 1", Long.class);
    }

    private JsonNode createSession(Long resumeId, Long jobId, Integer plannedTurns, String userRole,
            String transcriptRetention) throws Exception {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("mode", "MOCK_INTERVIEW");
        body.put("userRole", userRole);
        if (resumeId != null) {
            body.put("resumeId", resumeId);
        }
        if (jobId != null) {
            body.put("jobId", jobId);
        }
        if (plannedTurns != null) {
            body.put("plannedTurns", plannedTurns);
        }
        if (transcriptRetention != null) {
            body.put("transcriptRetention", transcriptRetention);
        }
        return postJson("/interview/sessions", MAPPER.writeValueAsString(body));
    }

    private long messageCount(long chatSessionId) {
        Integer count = jdbc.queryForObject(
                "SELECT COUNT(*) FROM chat_message WHERE session_id = ? AND status = 'COMPLETED'",
                Integer.class, chatSessionId);
        return count == null ? 0 : count;
    }

    private long[] setupTwoMustRequirements() {
        long resumeId = insertResume();
        insertFact(resumeId, "RESPONSIBILITY", "负责 Redis 缓存重构", "Redis,缓存");
        insertFact(resumeId, "TECH_USAGE", "熟悉 Kafka", "Kafka");
        long jobId = insertJob("面试计划岗位");
        insertRequirement(jobId, "MUST", "Redis", 0);
        insertRequirement(jobId, "MUST", "Kafka", 1);
        insertRequirement(jobId, "NICE", "Go", 2);
        insertRequirement(jobId, "DOMAIN", "支付", 3);
        return new long[] {resumeId, jobId};
    }

    // ---------- tests ----------

    @Test
    void planPrioritizesMustTopicsAndDoesNotMechanicallyCoverCategories() throws Exception {
        long[] ids = setupTwoMustRequirements();
        long resumeId = ids[0];
        long jobId = ids[1];

        JsonNode twoTurns = createSession(resumeId, jobId, 2, "CANDIDATE", null);
        long sessionId2 = twoTurns.path("id").asLong();
        JsonNode first = next(sessionId2, 200);

        assertThat(first.path("kind").asText()).isEqualTo("QUESTION");
        assertThat(first.path("turnNo").asInt()).isEqualTo(1);
        assertThat(first.path("followUpNo").asInt()).isZero();
        assertThat(first.path("finished").asBoolean()).isFalse();
        assertThat(first.path("plan").path("configuredTurns").asInt()).isEqualTo(2);
        assertThat(first.path("plan").path("totalTurns").asInt()).isEqualTo(2);
        JsonNode items = first.path("plan").path("items");
        assertThat(items).hasSize(2);
        Set<String> categories = new LinkedHashSet<>();
        Set<String> skills = new LinkedHashSet<>();
        for (JsonNode item : items) {
            categories.add(item.path("category").asText());
            skills.add(item.path("skill").asText());
        }
        // 不机械“每类各一题”：两题都来自 MUST，而不是 MUST/NICE/DOMAIN 各取一个
        assertThat(categories).containsExactly("MUST");
        assertThat(skills).containsExactlyInAnyOrder("Redis", "Kafka");
        assertThat(items.get(0).path("asked").asBoolean()).isTrue();
        assertThat(items.get(1).path("asked").asBoolean()).isFalse();
        assertThat(first.path("topic").path("category").asText()).isEqualTo("MUST");
        assertThat(first.path("question").asText()).isEqualTo(items.get(0).path("question").asText());
        assertThat(first.path("notice").isMissingNode()).isTrue();

        // 计划生成（matching.preview）不持久化匹配结果
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM profile_job_match", Integer.class)).isZero();

        JsonNode fourTurns = createSession(resumeId, jobId, 4, "CANDIDATE", null);
        long sessionId4 = fourTurns.path("id").asLong();
        JsonNode second = next(sessionId4, 200);
        assertThat(second.path("plan").path("totalTurns").asInt()).isEqualTo(4);
        Set<String> categories4 = new LinkedHashSet<>();
        Set<String> skills4 = new LinkedHashSet<>();
        for (JsonNode item : second.path("plan").path("items")) {
            categories4.add(item.path("category").asText());
            skills4.add(item.path("skill").asText());
        }
        assertThat(categories4).containsExactlyInAnyOrder("MUST", "NICE", "DOMAIN");
        assertThat(skills4).containsExactlyInAnyOrder("Redis", "Kafka", "Go", "支付");
    }

    @Test
    void vagueAnswersTriggerAtMostThreeFollowUpsThenAdvanceAndResetPerQuestion() throws Exception {
        long[] ids = setupTwoMustRequirements();
        JsonNode created = createSession(ids[0], ids[1], 2, "CANDIDATE", null);
        long id = created.path("id").asLong();
        long chatSessionId = created.path("sessionId").asLong();

        JsonNode first = next(id, 200);
        String firstQuestion = first.path("question").asText();
        String firstSkill = first.path("topic").path("skill").asText();
        Set<String> seen = new LinkedHashSet<>();
        seen.add(firstQuestion);

        for (int followUp = 1; followUp <= 3; followUp++) {
            JsonNode answered = answer(id, VAGUE_ANSWER);
            assertThat(answered.path("analysis").path("verdict").asText()).isEqualTo("VAGUE");
            assertThat(answered.path("analysis").path("depth").asText()).isEqualTo("SHALLOW");
            assertThat(answered.path("followUpNo").asInt()).isEqualTo(followUp - 1);
            assertThat(answered.path("followUpExpected").asBoolean()).isTrue();
            assertThat(answered.path("followUpLimit").asInt()).isEqualTo(3);

            JsonNode follow = next(id, 200);
            assertThat(follow.path("kind").asText()).isEqualTo("FOLLOW_UP");
            assertThat(follow.path("turnNo").asInt()).isEqualTo(1);
            assertThat(follow.path("followUpNo").asInt()).isEqualTo(followUp);
            assertThat(follow.path("analysis").path("verdict").asText()).isEqualTo("VAGUE");
            String question = follow.path("question").asText();
            assertThat(seen.add(question)).as("追问不应重复：%s", question).isTrue();
            if (followUp == 1) {
                assertThat(question).contains(firstSkill).contains("实际做法");
            }
        }

        // 第 3 次追问后的回答：即使仍含糊也不再追问
        JsonNode afterLimit = answer(id, VAGUE_ANSWER);
        assertThat(afterLimit.path("followUpNo").asInt()).isEqualTo(3);
        assertThat(afterLimit.path("followUpExpected").asBoolean()).isFalse();
        assertThat(afterLimit.path("analysis").path("verdict").asText()).isEqualTo("VAGUE");

        // 达到上限 → 推进到下一道主问题
        JsonNode secondMain = next(id, 200);
        assertThat(secondMain.path("kind").asText()).isEqualTo("QUESTION");
        assertThat(secondMain.path("turnNo").asInt()).isEqualTo(2);
        assertThat(secondMain.path("followUpNo").asInt()).isZero();
        assertThat(secondMain.path("plan").path("items").get(0).path("asked").asBoolean()).isTrue();
        assertThat(seen.add(secondMain.path("question").asText())).isTrue();

        // 追问计数按主问题重置
        JsonNode secondAnswer = answer(id, VAGUE_ANSWER);
        assertThat(secondAnswer.path("followUpNo").asInt()).isZero();
        assertThat(secondAnswer.path("followUpExpected").asBoolean()).isTrue();
        JsonNode secondFollow = next(id, 200);
        assertThat(secondFollow.path("kind").asText()).isEqualTo("FOLLOW_UP");
        assertThat(secondFollow.path("turnNo").asInt()).isEqualTo(2);
        assertThat(secondFollow.path("followUpNo").asInt()).isEqualTo(1);
        assertThat(seen.add(secondFollow.path("question").asText())).isTrue();

        assertThat(seen).hasSize(6);
        // q1,a1,fu1,a2,fu2,a3,fu3,a4,q2,a5,fu(q2) = 11
        assertThat(messageCount(chatSessionId)).isEqualTo(11);
    }

    @Test
    void wrongAnswerTriggersCorrectionReferencingConfirmedFact() throws Exception {
        long resumeId = insertResume();
        long factId = insertFact(resumeId, "RESPONSIBILITY", "负责 Redis 缓存重构", "Redis,缓存");
        long jobId = insertJob("纠偏岗位");
        insertRequirement(jobId, "MUST", "Redis", 0);
        JsonNode created = createSession(resumeId, jobId, 1, "CANDIDATE", null);
        long id = created.path("id").asLong();

        JsonNode first = next(id, 200);
        assertThat(first.path("topic").path("skill").asText()).isEqualTo("Redis");

        JsonNode answered = answer(id, "我没有用过 Redis，也不太了解缓存");
        assertThat(answered.path("analysis").path("verdict").asText()).isEqualTo("WRONG");
        assertThat(answered.path("analysis").path("correctness").asText()).isEqualTo("CONTRADICTION");
        assertThat(answered.path("analysis").path("referencedFactIds").get(0).asLong())
                .isEqualTo(factId);
        assertThat(answered.path("analysis").path("reason").asText()).contains("不一致");
        assertThat(answered.path("followUpExpected").asBoolean()).isTrue();

        JsonNode correction = next(id, 200);
        assertThat(correction.path("kind").asText()).isEqualTo("CORRECTION");
        assertThat(correction.path("turnNo").asInt()).isEqualTo(1);
        assertThat(correction.path("followUpNo").asInt()).isEqualTo(1);
        assertThat(correction.path("analysis").path("verdict").asText()).isEqualTo("WRONG");
        String question = correction.path("question").asText();
        assertThat(question).contains("先更正一下")
                .contains("已确认")
                .contains("负责 Redis 缓存重构")
                .contains("Redis");

        // 纠偏只引用已确认事实，不修改事实内容
        assertThat(jdbc.queryForObject(
                "SELECT content FROM project_fact WHERE id = ?", String.class, factId))
                .isEqualTo("负责 Redis 缓存重构");
    }

    @Test
    void clearAnswerAdvancesNextIsIdempotentWhilePendingAndFinishesAfterPlan() throws Exception {
        long[] ids = setupTwoMustRequirements();
        JsonNode created = createSession(ids[0], ids[1], 2, "CANDIDATE", "SAVE");
        long id = created.path("id").asLong();
        long chatSessionId = created.path("sessionId").asLong();

        JsonNode first = next(id, 200);
        String firstQuestion = first.path("question").asText();
        long afterFirst = messageCount(chatSessionId);
        assertThat(afterFirst).isEqualTo(1);

        // 未回答前重复 /next 幂等：返回同一问题、不再写入消息
        JsonNode again = next(id, 200);
        assertThat(again.path("question").asText()).isEqualTo(firstQuestion);
        assertThat(again.path("kind").asText()).isEqualTo("QUESTION");
        assertThat(messageCount(chatSessionId)).isEqualTo(afterFirst);

        JsonNode firstAnswer = answer(id, DETAILED_ANSWER);
        assertThat(firstAnswer.path("analysis").path("verdict").asText()).isEqualTo("CLEAR");
        assertThat(firstAnswer.path("followUpExpected").asBoolean()).isFalse();
        assertThat(firstAnswer.path("analysis").path("tradeoff").asText()).isEqualTo("PRESENT");

        JsonNode second = next(id, 200);
        assertThat(second.path("kind").asText()).isEqualTo("QUESTION");
        assertThat(second.path("turnNo").asInt()).isEqualTo(2);
        assertThat(second.path("followUpNo").asInt()).isZero();
        String secondQuestion = second.path("question").asText();
        assertThat(secondQuestion).isNotEqualTo(firstQuestion);
        assertThat(messageCount(chatSessionId)).isEqualTo(afterFirst + 2);

        JsonNode secondAnswer = answer(id, DETAILED_ANSWER);
        assertThat(secondAnswer.path("analysis").path("verdict").asText()).isEqualTo("CLEAR");
        assertThat(secondAnswer.path("followUpExpected").asBoolean()).isFalse();

        long beforeFinish = messageCount(chatSessionId);
        JsonNode finished = next(id, 200);
        assertThat(finished.path("kind").asText()).isEqualTo("FINISHED");
        assertThat(finished.path("finished").asBoolean()).isTrue();
        assertThat(finished.has("question")).isFalse();
        assertThat(finished.has("topic")).isFalse();
        assertThat(finished.path("notice").asText()).contains("全部完成");
        for (JsonNode item : finished.path("plan").path("items")) {
            assertThat(item.path("asked").asBoolean()).isTrue();
        }
        assertThat(messageCount(chatSessionId)).isEqualTo(beforeFinish);

        JsonNode finish = postJson("/interview/sessions/" + id + "/finish", "{}");
        assertThat(finish.path("status").asText()).isEqualTo("FINISHED");
    }

    @Test
    void fallbackPlansWorkForJobOnlyResumeOnlyAndNoContext() throws Exception {
        // 仅岗位
        long jobId = insertJob("仅岗位");
        insertRequirement(jobId, "MUST", "Redis", 0);
        insertRequirement(jobId, "NICE", "Kafka", 1);
        JsonNode jobSession = createSession(null, jobId, 2, "CANDIDATE", null);
        JsonNode jobNext = next(jobSession.path("id").asLong(), 200);
        assertThat(jobNext.path("notice").asText()).contains("未选择简历");
        assertThat(jobNext.path("plan").path("totalTurns").asInt()).isEqualTo(2);
        assertThat(jobNext.path("plan").path("items").get(0).path("category").asText()).isEqualTo("MUST");
        assertThat(jobNext.path("question").asText()).contains("Redis");

        // 仅简历（按事实生成）
        long resumeId = insertResume();
        long factId = insertFact(resumeId, "RESPONSIBILITY", "负责 Redis 缓存重构", "Redis,缓存");
        JsonNode resumeSession = createSession(resumeId, null, 2, "CANDIDATE", null);
        JsonNode resumeNext = next(resumeSession.path("id").asLong(), 200);
        assertThat(resumeNext.path("notice").asText()).contains("未选择岗位");
        assertThat(resumeNext.path("topic").path("status").asText()).isEqualTo("FACT");
        assertThat(resumeNext.path("topic").path("factIds").get(0).asLong()).isEqualTo(factId);
        assertThat(resumeNext.path("question").asText()).contains("简历中提到")
                .contains("负责 Redis 缓存重构");

        // 都没有：通用问题
        JsonNode bareSession = createSession(null, null, 3, "CANDIDATE", null);
        JsonNode bareNext = next(bareSession.path("id").asLong(), 200);
        assertThat(bareNext.path("notice").asText()).contains("通用");
        assertThat(bareNext.path("plan").path("totalTurns").asInt()).isEqualTo(3);
        assertThat(bareNext.path("question").asText()).isNotBlank();

        // 有简历+岗位但岗位没有要求 → 退回简历事实，并保留“无可用要求”提示
        long emptyJob = insertJob("空要求岗位");
        JsonNode fallbackSession = createSession(resumeId, emptyJob, 2, "CANDIDATE", null);
        JsonNode fallbackNext = next(fallbackSession.path("id").asLong(), 200);
        assertThat(fallbackNext.path("notice").asText()).contains("没有可用的要求");
        assertThat(fallbackNext.path("topic").path("status").asText()).isEqualTo("FACT");
        assertThat(fallbackNext.path("plan").path("totalTurns").asInt()).isEqualTo(1);

        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM profile_job_match", Integer.class)).isZero();
    }

    @Test
    void guardsForRoleStatusAndAnswerOrdering() throws Exception {
        // 面试官角色不走 AI 面试官流程
        JsonNode interviewer = createSession(null, null, 2, "INTERVIEWER", null);
        long interviewerId = interviewer.path("id").asLong();
        assertThat(postExpect("/interview/sessions/" + interviewerId + "/next", "{}", 400)
                .getResponse().getContentAsString(StandardCharsets.UTF_8))
                .contains("COMMON_VALIDATION_FAILED").contains("userRole");
        assertThat(postExpect("/interview/sessions/" + interviewerId + "/answers",
                MAPPER.writeValueAsString(Map.of("answer", "请问 Redis 原理")), 400)
                .getResponse().getContentAsString(StandardCharsets.UTF_8))
                .contains("COMMON_VALIDATION_FAILED");

        // 未先调用 /next 不能提交回答
        JsonNode candidate = createSession(null, null, 2, "CANDIDATE", null);
        long candidateId = candidate.path("id").asLong();
        assertThat(postExpect("/interview/sessions/" + candidateId + "/answers",
                MAPPER.writeValueAsString(Map.of("answer", "回答")), 400)
                .getResponse().getContentAsString(StandardCharsets.UTF_8))
                .contains("没有待回答的问题");

        // 空白回答被 Bean Validation 拒绝
        next(candidateId, 200);
        assertThat(postExpect("/interview/sessions/" + candidateId + "/answers",
                "{\"answer\":\"   \"}", 400)
                .getResponse().getContentAsString(StandardCharsets.UTF_8))
                .contains("COMMON_VALIDATION_FAILED");

        // 提交一次后可再次校验：没有待回答问题（需先 /next）
        JsonNode answered = answer(candidateId, VAGUE_ANSWER);
        assertThat(answered.path("analysis").path("verdict").asText()).isEqualTo("VAGUE");
        assertThat(postExpect("/interview/sessions/" + candidateId + "/answers",
                MAPPER.writeValueAsString(Map.of("answer", "再答一次")), 400)
                .getResponse().getContentAsString(StandardCharsets.UTF_8))
                .contains("没有待回答的问题");

        // 已结束的会话 → 409 INTERVIEW_SESSION_CLOSED
        JsonNode saved = createSession(null, null, 2, "CANDIDATE", "SAVE");
        long savedId = saved.path("id").asLong();
        postJson("/interview/sessions/" + savedId + "/finish", "{}");
        assertThat(postExpect("/interview/sessions/" + savedId + "/next", "{}", 409)
                .getResponse().getContentAsString(StandardCharsets.UTF_8))
                .contains("INTERVIEW_SESSION_CLOSED");
        assertThat(postExpect("/interview/sessions/" + savedId + "/answers",
                MAPPER.writeValueAsString(Map.of("answer", "回答")), 409)
                .getResponse().getContentAsString(StandardCharsets.UTF_8))
                .contains("INTERVIEW_SESSION_CLOSED");

        // 不存在的会话
        assertThat(postExpect("/interview/sessions/999999/next", "{}", 404)
                .getResponse().getContentAsString(StandardCharsets.UTF_8))
                .contains("COMMON_NOT_FOUND");
        assertThat(postExpect("/interview/sessions/999999/answers",
                MAPPER.writeValueAsString(Map.of("answer", "回答")), 404)
                .getResponse().getContentAsString(StandardCharsets.UTF_8))
                .contains("COMMON_NOT_FOUND");
    }
}
