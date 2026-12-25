package com.interviewcopilot.chat;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.interviewcopilot.provider.ProviderService;
import com.interviewcopilot.provider.dto.ProviderCreateRequest;
import com.interviewcopilot.provider.dto.ProviderResponse;
import com.interviewcopilot.support.StubCredentialService;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

/**
 * IT-EVID-004：`/chat/completions` 的可选证据化字段（TASK-080）。
 *
 * <p>覆盖：证据模式三区 Prompt、结构化输出核查、回答状态/证据/缺口 SSE 扩展、
 * PRINCIPLE 模式兜底、解析失败降级、preflight 校验，以及**不传 resumeId 时 V0.1 行为不变**。
 */
@SpringBootTest(properties = {
        "app.ai.connect-timeout-ms=1000",
        "app.ai.first-byte-timeout-ms=2000",
        "app.ai.idle-timeout-ms=2000",
        "app.ai.total-timeout-ms=6000",
        "spring.main.allow-bean-definition-overriding=true"
})
@AutoConfigureMockMvc
@Import(StubCredentialService.Config.class)
@EnabledOnOs(OS.WINDOWS)
class EvidenceChatEndpointTest {

    private static final String TOKEN = "test-local-token-0123456789abcdef";
    private static final String API_KEY = "sk-evidence-chat-secret-1234";
    private static final ObjectMapper MAPPER = new ObjectMapper();

    private static HttpServer stub;
    private static String baseUrl;
    private static volatile String mode = "normal";
    private static volatile long factId = 0L;
    private static final AtomicReference<String> lastRequestBody = new AtomicReference<>();
    private static final AtomicInteger chatHits = new AtomicInteger();

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ProviderService providerService;

    @Autowired
    private StubCredentialService credentials;

    @Autowired
    private JdbcTemplate jdbc;

    private final List<ProviderResponse> providers = new ArrayList<>();

    @BeforeAll
    static void startStub() throws IOException {
        stub = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        stub.createContext("/", EvidenceChatEndpointTest::handle);
        stub.setExecutor(Executors.newFixedThreadPool(8));
        stub.start();
        baseUrl = "http://127.0.0.1:" + stub.getAddress().getPort() + "/v1";
    }

    @AfterAll
    static void stopStub() {
        if (stub != null) {
            stub.stop(0);
        }
    }

    private static String structuredAnswer() {
        return """
                {"answerMarkdown":"我负责 Redis 缓存重构。缓存击穿可通过互斥重建解决。",
                 "usedFactIds":[%d],
                 "claims":[
                   {"text":"我负责 Redis 缓存重构","factId":%d,"kind":"PROJECT"},
                   {"text":"缓存击穿可通过互斥重建解决","factId":null,"kind":"GENERAL"}],
                 "gaps":["补充一个待确认缺口"],
                 "followUps":["如果缓存雪崩怎么办？"]}
                """.formatted(factId, factId);
    }

    private static void handle(HttpExchange exchange) throws IOException {
        if (!exchange.getRequestURI().getPath().endsWith("/chat/completions")) {
            exchange.sendResponseHeaders(404, -1);
            exchange.close();
            return;
        }
        chatHits.incrementAndGet();
        String requestBody = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
        lastRequestBody.set(requestBody);

        exchange.getResponseHeaders().add("Content-Type", "text/event-stream");
        exchange.sendResponseHeaders(200, 0);
        try (OutputStream out = exchange.getResponseBody()) {
            List<String> chunks = switch (mode) {
                case "plain" -> List.of("我负责 Redis 缓存重构。");
                default -> split(structuredAnswer(), 40);
            };
            for (String chunk : chunks) {
                write(out, "data: {\"choices\":[{\"delta\":{\"content\":"
                        + quote(chunk) + "}}]}");
            }
            write(out, "data: {\"choices\":[{\"delta\":{},\"finish_reason\":\"stop\"}],"
                    + "\"usage\":{\"prompt_tokens\":48,\"completion_tokens\":20}}");
            write(out, "data: [DONE]");
        }
    }

    private static List<String> split(String value, int size) {
        List<String> chunks = new ArrayList<>();
        for (int i = 0; i < value.length(); i += size) {
            chunks.add(value.substring(i, Math.min(value.length(), i + size)));
        }
        return chunks;
    }

    private static String quote(String value) {
        try {
            return MAPPER.writeValueAsString(value);
        } catch (IOException error) {
            throw new IllegalStateException(error);
        }
    }

    private static void write(OutputStream out, String line) throws IOException {
        out.write((line + "\n\n").getBytes(StandardCharsets.UTF_8));
        out.flush();
    }

    private long createProvider() {
        ProviderResponse provider = providerService.create(new ProviderCreateRequest(
                "evidence-" + UUID.randomUUID().toString().substring(0, 8),
                "证据问答测试", "OPENAI_COMPATIBLE", baseUrl, API_KEY, null, true, 950));
        providers.add(provider);
        jdbc.update("""
                INSERT INTO ai_model (provider_id, model_key, display_name, context_window,
                                      max_output_tokens, supports_stream, supports_reasoning,
                                      default_temperature, is_default, enabled, sort_order)
                VALUES (?, 'chat-model', 'Chat Model', 8192, 2048, 1, 0, 0.7, 0, 1, 0)
                """, provider.id());
        return provider.id();
    }

    @BeforeEach
    void setUp() {
        mode = "normal";
        factId = 0L;
        lastRequestBody.set(null);
        chatHits.set(0);
        credentials.reset();
    }

    @AfterEach
    void tearDown() {
        jdbc.update("DELETE FROM answer_evidence");
        jdbc.update("DELETE FROM interview_evaluation");
        jdbc.update("DELETE FROM interview_session");
        jdbc.update("DELETE FROM profile_job_match");
        jdbc.update("DELETE FROM job_requirement");
        jdbc.update("DELETE FROM job_profile");
        jdbc.update("DELETE FROM project_fact_source");
        jdbc.update("DELETE FROM project_fact");
        jdbc.update("DELETE FROM project_experience");
        jdbc.update("DELETE FROM work_experience");
        jdbc.update("DELETE FROM resume_document");
        jdbc.update("DELETE FROM chat_message");
        jdbc.update("DELETE FROM chat_session");
        jdbc.update("DELETE FROM ai_call_log");
        for (ProviderResponse provider : providers) {
            try {
                providerService.delete(provider.id());
            } catch (RuntimeException ignored) {
                // 已删除
            }
        }
        providers.clear();
    }

    private long insertResume() {
        jdbc.update("""
                INSERT INTO resume_document (title, source_type, content_text)
                VALUES ('证据问答简历', 'TEXT', 'RESUME-FULL-TEXT-SECRET 不应进入提示词')
                """);
        return jdbc.queryForObject("SELECT id FROM resume_document ORDER BY id DESC LIMIT 1", Long.class);
    }

    private long insertFact(long resumeId, String content) {
        jdbc.update("""
                INSERT INTO project_fact
                    (resume_id, category, content, tech_terms, source_type, confirm_status)
                VALUES (?, 'RESPONSIBILITY', ?, 'Redis', 'USER_CONFIRMED', 'CONFIRMED')
                """, resumeId, content);
        return jdbc.queryForObject(
                "SELECT id FROM project_fact WHERE resume_id = ? AND content = ?",
                Long.class, resumeId, content);
    }

    private long insertJob() {
        jdbc.update("INSERT INTO job_profile (title, raw_text) VALUES ('证据问答岗位', 'JD 原文')");
        return jdbc.queryForObject("SELECT id FROM job_profile ORDER BY id DESC LIMIT 1", Long.class);
    }

    private void insertRequirement(long jobId, String category, String skill) {
        jdbc.update("""
                INSERT INTO job_requirement (job_id, category, skill, sort_order)
                VALUES (?, ?, ?, 0)
                """, jobId, category, skill);
    }

    private String requestBody(
            String requestId, long providerId, Long sessionId, Long resumeId, Long jobId,
            String answerMode, boolean stream) {
        StringBuilder json = new StringBuilder();
        json.append("{\"requestId\":\"").append(requestId).append("\",")
                .append("\"sessionId\":").append(sessionId == null ? "null" : sessionId).append(',')
                .append("\"question\":\"请介绍 Redis 缓存经验\",")
                .append("\"providerId\":").append(providerId).append(',')
                .append("\"modelKey\":\"chat-model\",")
                .append("\"stream\":").append(stream);
        if (resumeId != null) {
            json.append(",\"resumeId\":").append(resumeId);
        }
        if (jobId != null) {
            json.append(",\"jobId\":").append(jobId);
        }
        if (answerMode != null) {
            json.append(",\"answerMode\":\"").append(answerMode).append('"');
        }
        json.append('}');
        return json.toString();
    }

    private MvcResult perform(String payload) throws Exception {
        return mockMvc.perform(post("/chat/completions")
                        .header("X-ICP-Token", TOKEN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload))
                .andExpect(status().isOk())
                .andReturn();
    }

    /** 解析 SSE 文本为 (event, data) 列表。 */
    private static List<Map.Entry<String, JsonNode>> events(String body) {
        List<Map.Entry<String, JsonNode>> events = new ArrayList<>();
        for (String frame : body.split("\n\n")) {
            String event = null;
            StringBuilder data = new StringBuilder();
            for (String line : frame.split("\n")) {
                if (line.startsWith("event:")) {
                    event = line.substring("event:".length()).trim();
                } else if (line.startsWith("data:")) {
                    data.append(line.substring("data:".length()).trim());
                }
            }
            if (event != null && data.length() > 0) {
                try {
                    events.add(Map.entry(event, MAPPER.readTree(data.toString())));
                } catch (Exception error) {
                    throw new IllegalStateException("无法解析 SSE data: " + data, error);
                }
            }
        }
        return events;
    }

    private static String deltas(List<Map.Entry<String, JsonNode>> events) {
        StringBuilder text = new StringBuilder();
        for (Map.Entry<String, JsonNode> event : events) {
            if ("delta".equals(event.getKey())) {
                text.append(event.getValue().path("content").asText(""));
            }
        }
        return text.toString();
    }

    private static JsonNode eventData(List<Map.Entry<String, JsonNode>> events, String name) {
        return events.stream()
                .filter(event -> name.equals(event.getKey()))
                .map(Map.Entry::getValue)
                .findFirst()
                .orElseThrow(() -> new AssertionError("缺少 SSE 事件：" + name));
    }

    private static int countEvents(List<Map.Entry<String, JsonNode>> events, String name) {
        return (int) events.stream().filter(event -> name.equals(event.getKey())).count();
    }

    @Test
    void evidenceModeStreamsVerifiedAnswerWithScopeEvidenceAndGaps() throws Exception {
        long resumeId = insertResume();
        factId = insertFact(resumeId, "负责 Redis 缓存重构");
        long jobId = insertJob();
        insertRequirement(jobId, "MUST", "Redis");
        long providerId = createProvider();

        MvcResult result = perform(requestBody(
                "req-" + UUID.randomUUID(), providerId, null, resumeId, jobId, "STANDARD", true));
        String body = result.getResponse().getContentAsString(StandardCharsets.UTF_8);
        List<Map.Entry<String, JsonNode>> events = events(body);

        // 事件顺序：start → delta* → usage → done，且无 error
        assertThat(events.get(0).getKey()).isEqualTo("start");
        assertThat(countEvents(events, "error")).isZero();
        assertThat(countEvents(events, "delta")).isGreaterThanOrEqualTo(1);
        assertThat(events.get(events.size() - 2).getKey()).isEqualTo("usage");
        assertThat(events.get(events.size() - 1).getKey()).isEqualTo("done");

        JsonNode start = eventData(events, "start");
        assertThat(start.path("answerMode").asText()).isEqualTo("STANDARD");
        JsonNode scope = start.path("sendScope");
        assertThat(scope.path("resumeId").asLong()).isEqualTo(resumeId);
        assertThat(scope.path("jobId").asLong()).isEqualTo(jobId);
        assertThat(scope.path("facts")).hasSize(1);
        assertThat(scope.path("facts").get(0).path("content").asText()).isEqualTo("负责 Redis 缓存重构");
        assertThat(scope.path("facts").get(0).path("confirmStatus").asText()).isEqualTo("CONFIRMED");
        assertThat(scope.path("jobRequirements").get(0).path("skill").asText()).isEqualTo("Redis");
        assertThat(scope.path("coverage").path("topK").asInt()).isEqualTo(8);
        assertThat(scope.path("generalKnowledgeInstruction").asText()).contains("不得表述为用户经历");
        assertThat(scope.toString()).doesNotContain("RESUME-FULL-TEXT-SECRET");

        // 已核查的 answerMarkdown 通过 delta 发出，不含原始 JSON
        String delta = deltas(events);
        assertThat(delta).isEqualTo("我负责 Redis 缓存重构。缓存击穿可通过互斥重建解决。");
        assertThat(delta).doesNotContain("answerMarkdown");

        JsonNode done = eventData(events, "done");
        assertThat(done.path("answerStatus").asText()).isEqualTo("SUPPORTED");
        assertThat(done.path("degraded").asBoolean()).isFalse();
        assertThat(done.path("usedFactIds").get(0).asLong()).isEqualTo(factId);
        assertThat(done.path("gaps").toString()).contains("缺量化指标").contains("补充一个待确认缺口");
        assertThat(done.path("followUps").get(0).asText()).isEqualTo("如果缓存雪崩怎么办？");
        assertThat(done.path("evidence").get(0).path("factId").asLong()).isEqualTo(factId);
        assertThat(done.path("evidence").get(0).path("used").asBoolean()).isTrue();
        assertThat(done.path("claims").get(0).path("support").asText()).isEqualTo("SUPPORTED");

        // 上游请求：三区 Prompt 包含事实与岗位要求，但绝不含简历全文
        String upstream = lastRequestBody.get();
        assertThat(upstream).contains("ZONE1_USER_FACTS_START")
                .contains("ZONE2_JOB_REQUIREMENTS_START")
                .contains("负责 Redis 缓存重构")
                .contains("要求")
                .contains("Redis");
        assertThat(upstream).doesNotContain("RESUME-FULL-TEXT-SECRET");

        // 落库：助手消息保存的是核查后的 Markdown；answer_evidence 有 PROJECT+GENERAL 两行
        long sessionId = start.path("sessionId").asLong();
        Long assistantId = jdbc.queryForObject(
                "SELECT id FROM chat_message WHERE session_id = ? AND role = 'assistant' ORDER BY id DESC LIMIT 1",
                Long.class, sessionId);
        assertThat(jdbc.queryForObject(
                "SELECT content FROM chat_message WHERE id = ?", String.class, assistantId))
                .isEqualTo("我负责 Redis 缓存重构。缓存击穿可通过互斥重建解决。");
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM answer_evidence WHERE assistant_message_id = ?",
                Integer.class, assistantId)).isEqualTo(2);
        assertThat(jdbc.queryForObject("""
                SELECT support_level FROM answer_evidence
                WHERE assistant_message_id = ? ORDER BY id LIMIT 1
                """, String.class, assistantId)).isEqualTo("SUPPORTED");
    }

    @Test
    void principleModeStripsPersonalExperienceAndMarksUnsupported() throws Exception {
        long resumeId = insertResume();
        factId = insertFact(resumeId, "负责 Redis 缓存重构");
        long providerId = createProvider();

        MvcResult result = perform(requestBody(
                "req-" + UUID.randomUUID(), providerId, null, resumeId, null, "PRINCIPLE", true));
        String body = result.getResponse().getContentAsString(StandardCharsets.UTF_8);
        List<Map.Entry<String, JsonNode>> events = events(body);

        String delta = deltas(events);
        assertThat(delta).doesNotContain("我负责 Redis 缓存重构");
        assertThat(delta).contains("缓存击穿可通过互斥重建解决");
        JsonNode done = eventData(events, "done");
        assertThat(done.path("answerStatus").asText()).isEqualTo("UNSUPPORTED");
        assertThat(done.path("usedFactIds")).isEmpty();
        assertThat(done.path("evidence").get(0).path("used").asBoolean()).isFalse();
        assertThat(done.path("claims").get(0).path("support").asText()).isEqualTo("UNSUPPORTED");
        assertThat(done.path("claims").get(0).path("reason").asText()).contains("PRINCIPLE");

        // 上游确实收到 PRINCIPLE 模式约束
        assertThat(lastRequestBody.get()).contains("PRINCIPLE").contains("原理模式");

        long sessionId = eventData(events, "start").path("sessionId").asLong();
        Long assistantId = jdbc.queryForObject(
                "SELECT id FROM chat_message WHERE session_id = ? AND role = 'assistant' ORDER BY id DESC LIMIT 1",
                Long.class, sessionId);
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM answer_evidence WHERE assistant_message_id = ? AND fact_id IS NULL",
                Integer.class, assistantId)).isEqualTo(2);
        assertThat(jdbc.queryForObject("""
                SELECT COUNT(*) FROM answer_evidence
                WHERE assistant_message_id = ? AND support_level = 'UNSUPPORTED' AND fact_id IS NULL
                """, Integer.class, assistantId)).isEqualTo(1);
        assertThat(jdbc.queryForObject(
                "SELECT content FROM chat_message WHERE id = ?", String.class, assistantId))
                .doesNotContain("我负责 Redis 缓存重构");
    }

    @Test
    void withoutResumeIdKeepsV01BehaviorAndIgnoresAnswerMode() throws Exception {
        long providerId = createProvider();

        MvcResult result = perform(requestBody(
                "req-" + UUID.randomUUID(), providerId, null, null, null, "PRINCIPLE", true));
        String body = result.getResponse().getContentAsString(StandardCharsets.UTF_8);
        List<Map.Entry<String, JsonNode>> events = events(body);

        JsonNode start = eventData(events, "start");
        assertThat(start.has("sendScope")).isFalse();
        assertThat(start.has("answerMode")).isFalse();
        JsonNode done = eventData(events, "done");
        assertThat(done.has("answerStatus")).isFalse();
        assertThat(done.has("evidence")).isFalse();

        // V0.1 路径直接转发上游原文（即模型返回的 JSON 字符串）
        assertThat(deltas(events)).isEqualTo(structuredAnswer());
        assertThat(lastRequestBody.get()).doesNotContain("ZONE1_USER_FACTS_START")
                .doesNotContain("PRINCIPLE 模式");
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM answer_evidence", Integer.class)).isZero();
    }

    @Test
    void parseFailureFallsBackToPlainTextWithDegradedUnsupported() throws Exception {
        long resumeId = insertResume();
        factId = insertFact(resumeId, "负责 Redis 缓存重构");
        mode = "plain";
        long providerId = createProvider();

        MvcResult result = perform(requestBody(
                "req-" + UUID.randomUUID(), providerId, null, resumeId, null, "STANDARD", true));
        String body = result.getResponse().getContentAsString(StandardCharsets.UTF_8);
        List<Map.Entry<String, JsonNode>> events = events(body);

        String delta = deltas(events);
        assertThat(delta).contains("我负责 Redis 缓存重构。").contains("已降级为纯文本");
        JsonNode done = eventData(events, "done");
        assertThat(done.path("answerStatus").asText()).isEqualTo("UNSUPPORTED");
        assertThat(done.path("degraded").asBoolean()).isTrue();
        assertThat(done.path("gaps").toString()).contains("无法解析");
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM answer_evidence", Integer.class)).isZero();
    }

    @Test
    void nonStreamEvidenceModeReturnsVerifiedMarkdownAndPersists() throws Exception {
        long resumeId = insertResume();
        factId = insertFact(resumeId, "负责 Redis 缓存重构");
        long providerId = createProvider();

        mockMvc.perform(post("/chat/completions")
                        .header("X-ICP-Token", TOKEN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(requestBody(
                                "req-" + UUID.randomUUID(), providerId, null, resumeId, null,
                                "STANDARD", false)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.message.content")
                        .value("我负责 Redis 缓存重构。缓存击穿可通过互斥重建解决。"))
                .andExpect(jsonPath("$.data.message.status").value("COMPLETED"));

        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM answer_evidence", Integer.class)).isEqualTo(2);
        assertThat(jdbc.queryForObject(
                "SELECT content FROM chat_message WHERE role = 'assistant' ORDER BY id DESC LIMIT 1",
                String.class)).doesNotContain("answerMarkdown");
    }

    @Test
    void preflightRejectsInvalidModeAndUnavailableTargetsBeforeStreaming() throws Exception {
        long providerId = createProvider();
        long resumeId = insertResume();

        // 非法模式
        mockMvc.perform(post("/chat/completions")
                        .header("X-ICP-Token", TOKEN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(requestBody(
                                "req-" + UUID.randomUUID(), providerId, null, resumeId, null, "BRIEF", true)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("COMMON_VALIDATION_FAILED"));

        // jobId 无 resumeId
        mockMvc.perform(post("/chat/completions")
                        .header("X-ICP-Token", TOKEN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(requestBody(
                                "req-" + UUID.randomUUID(), providerId, null, null, 1L, null, true)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("COMMON_VALIDATION_FAILED"));

        // 简历不存在（场景 9：删除简历后再提问必须明确报错）
        mockMvc.perform(post("/chat/completions")
                        .header("X-ICP-Token", TOKEN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(requestBody(
                                "req-" + UUID.randomUUID(), providerId, null, 999_999L, null, null, true)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.code").value("PROFILE_RESUME_NOT_FOUND"));

        // 岗位不存在
        mockMvc.perform(post("/chat/completions")
                        .header("X-ICP-Token", TOKEN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(requestBody(
                                "req-" + UUID.randomUUID(), providerId, null, resumeId, 999_999L, null, true)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.code").value("JOB_NOT_FOUND"));

        assertThat(chatHits.get()).isZero();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM chat_message", Integer.class)).isZero();
    }
}
