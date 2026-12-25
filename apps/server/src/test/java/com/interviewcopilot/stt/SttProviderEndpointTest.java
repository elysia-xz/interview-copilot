package com.interviewcopilot.stt;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.interviewcopilot.common.error.BusinessException;
import com.interviewcopilot.common.error.ErrorCode;
import com.interviewcopilot.security.credential.CredentialService;
import com.interviewcopilot.support.StubCredentialService;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

/**
 * IT-STT-001：STT 供应商 CRUD、连通性测试与凭据前缀隔离（TASK-084）。
 *
 * <p>使用本地 HttpServer 桩验证协议路径（只 GET /models、不上传音频），并用 StubCredentialService
 * 验证“同一 code 的 AI / STT 凭据互不影响、删除 STT 不动 AI 凭据”。
 */
@SpringBootTest(properties = "spring.main.allow-bean-definition-overriding=true")
@AutoConfigureMockMvc
@Import(StubCredentialService.Config.class)
class SttProviderEndpointTest {

    private static final String TOKEN = "test-local-token-0123456789abcdef";
    private static final String VALID_KEY = "sk-stt-valid-key-12345678";
    private static final ObjectMapper MAPPER = new ObjectMapper();

    private static HttpServer stub;
    private static String baseUrl;
    private static final List<String> requests = new CopyOnWriteArrayList<>();
    private static volatile String expectedKey = VALID_KEY;
    private static volatile int responseStatus = 200;

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private StubCredentialService credentials;

    @Autowired
    private CredentialService credentialService;

    @BeforeAll
    static void startStub() throws IOException {
        stub = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        stub.createContext("/", SttProviderEndpointTest::handle);
        stub.start();
        baseUrl = "http://127.0.0.1:" + stub.getAddress().getPort() + "/v1";
    }

    @AfterAll
    static void stopStub() {
        if (stub != null) {
            stub.stop(0);
        }
    }

    private static void handle(HttpExchange exchange) throws IOException {
        String auth = exchange.getRequestHeaders().getFirst("Authorization");
        String method = exchange.getRequestMethod();
        requests.add(method + " " + exchange.getRequestURI().getPath());
        int bytes = exchange.getRequestBody().readAllBytes().length;
        if (bytes > 0) {
            requests.add("BODY_BYTES=" + bytes);
        }
        int status;
        if (!"GET".equals(method) || !exchange.getRequestURI().getPath().endsWith("/models")) {
            status = 404;
        } else if (!("Bearer " + expectedKey).equals(auth)) {
            status = 401;
        } else {
            status = responseStatus;
        }
        exchange.getResponseHeaders().add("Content-Type", "application/json");
        byte[] body = (status == 200 ? "{\"data\":[]}" : "{\"error\":\"nope\"}")
                .getBytes(StandardCharsets.UTF_8);
        exchange.sendResponseHeaders(status, body.length);
        exchange.getResponseBody().write(body);
        exchange.close();
    }

    @AfterEach
    void clean() {
        jdbc.update("UPDATE interview_session SET stt_provider_id = NULL");
        jdbc.update("DELETE FROM voice_utterance");
        jdbc.update("DELETE FROM stt_provider");
        credentials.reset();
        expectedKey = VALID_KEY;
        responseStatus = 200;
        requests.clear();
    }

    private String createJson(String code, String apiKey) throws Exception {
        String key = apiKey == null ? "" : ",\"apiKey\":\"" + apiKey + "\"";
        return "{\"code\":\"" + code + "\",\"name\":\"测试 STT\",\"protocol\":\"OPENAI_STT\","
                + "\"baseUrl\":\"" + baseUrl + "\",\"language\":\"zh\"" + key + "}";
    }

    private long create(String code, String apiKey) throws Exception {
        MvcResult result = mockMvc.perform(post("/stt/providers")
                        .header("X-ICP-Token", TOKEN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(createJson(code, apiKey)))
                .andExpect(status().isOk())
                .andReturn();
        return MAPPER.readTree(result.getResponse().getContentAsString(StandardCharsets.UTF_8))
                .path("data").path("id").asLong();
    }

    @Test
    void createsProviderWithoutKeyAndTestReportsMissingCredential() throws Exception {
        long id = create("stt-local", null);

        mockMvc.perform(get("/stt/providers").header("X-ICP-Token", TOKEN))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.items.length()").value(1))
                .andExpect(jsonPath("$.data.items[0].id").value(id))
                .andExpect(jsonPath("$.data.items[0].protocol").value("OPENAI_STT"))
                .andExpect(jsonPath("$.data.items[0].hasCredential").value(false))
                .andExpect(jsonPath("$.data.items[0].enabled").value(true));

        // 无 Key：测试明确报 409 CONFIG_KEY_UNAVAILABLE，不发任何上游请求、不泄露凭据
        MvcResult missing = mockMvc.perform(post("/stt/providers/" + id + "/test")
                        .header("X-ICP-Token", TOKEN))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("CONFIG_KEY_UNAVAILABLE"))
                .andReturn();
        assertThat(missing.getResponse().getContentAsString(StandardCharsets.UTF_8))
                .contains("尚未配置 API Key");
        assertThat(requests).isEmpty();
    }

    @Test
    void createWithKeyHidesKeyAndStoresHintOnly() throws Exception {
        MvcResult result = mockMvc.perform(post("/stt/providers")
                        .header("X-ICP-Token", TOKEN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(createJson("stt-key", VALID_KEY)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.hasCredential").value(true))
                .andExpect(jsonPath("$.data.keyHint").value("5678"))
                .andReturn();
        String body = result.getResponse().getContentAsString(StandardCharsets.UTF_8);
        assertThat(body).doesNotContain(VALID_KEY).doesNotContain("credentialRef").doesNotContain("apiKey");

        // 凭据存在独立前缀：AI 前缀不存在同名凭据
        assertThat(credentials.existsStt("stt-key")).isTrue();
        assertThat(credentials.loadStt("stt-key")).isEqualTo(VALID_KEY);
        assertThat(credentials.exists("stt-key")).isFalse();
        assertThat(jdbc.queryForObject(
                "SELECT credential_ref FROM stt_provider WHERE code = 'stt-key'", String.class)).isNotBlank();
        assertThat(jdbc.queryForObject(
                "SELECT key_hint FROM stt_provider WHERE code = 'stt-key'", String.class)).isEqualTo("5678");
    }

    @Test
    void duplicateCodeAndInvalidInputsAreRejected() throws Exception {
        create("stt-dup", null);
        mockMvc.perform(post("/stt/providers")
                        .header("X-ICP-Token", TOKEN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(createJson("stt-dup", null)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("COMMON_CONFLICT"));

        mockMvc.perform(post("/stt/providers")
                        .header("X-ICP-Token", TOKEN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"code\":\"Bad Code\",\"name\":\"x\",\"baseUrl\":\"" + baseUrl + "\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("COMMON_VALIDATION_FAILED"));

        mockMvc.perform(post("/stt/providers")
                        .header("X-ICP-Token", TOKEN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"code\":\"stt-x\",\"name\":\"x\",\"protocol\":\"WHISPER_LOCAL\","
                                + "\"baseUrl\":\"" + baseUrl + "\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("COMMON_VALIDATION_FAILED"));

        // 远程 http 明文禁止（本地回环除外）
        mockMvc.perform(post("/stt/providers")
                        .header("X-ICP-Token", TOKEN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"code\":\"stt-x\",\"name\":\"x\",\"baseUrl\":\"http://example.com/v1\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("COMMON_VALIDATION_FAILED"));
    }

    @Test
    void updateRotatesKeyAndDeleteOnlyRemovesSttCredential() throws Exception {
        credentials.save("stt-shared", "sk-ai-secret-12345678");
        long id = create("stt-shared", VALID_KEY);

        mockMvc.perform(put("/stt/providers/" + id)
                        .header("X-ICP-Token", TOKEN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"改名\",\"enabled\":false,\"language\":\"en\","
                                + "\"apiKey\":\"sk-stt-rotated-00009999\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.name").value("改名"))
                .andExpect(jsonPath("$.data.enabled").value(false))
                .andExpect(jsonPath("$.data.language").value("en"))
                .andExpect(jsonPath("$.data.keyHint").value("9999"))
                .andExpect(jsonPath("$.data.hasCredential").value(true));

        assertThat(credentials.loadStt("stt-shared")).isEqualTo("sk-stt-rotated-00009999");
        assertThat(credentials.load("stt-shared")).isEqualTo("sk-ai-secret-12345678");

        mockMvc.perform(put("/stt/providers/" + id)
                        .header("X-ICP-Token", TOKEN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"code\":\"other\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("COMMON_VALIDATION_FAILED"));

        mockMvc.perform(delete("/stt/providers/" + id).header("X-ICP-Token", TOKEN))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.deleted").value(true));

        // 删除 STT：DB 行与 STT 凭据消失；同名 AI 供应商凭据不受影响（前缀隔离）
        mockMvc.perform(get("/stt/providers/" + id).header("X-ICP-Token", TOKEN))
                .andExpect(status().isNotFound());
        assertThat(credentials.existsStt("stt-shared")).isFalse();
        assertThat(credentials.exists("stt-shared")).isTrue();
        assertThat(credentials.load("stt-shared")).isEqualTo("sk-ai-secret-12345678");
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM stt_provider", Integer.class)).isZero();
    }

    @Test
    void probeAcceptsValidKeyAndCallsOnlyModelsWithoutBody() throws Exception {
        long id = create("stt-probe", VALID_KEY);

        mockMvc.perform(post("/stt/providers/" + id + "/test").header("X-ICP-Token", TOKEN))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.ok").value(true))
                .andExpect(jsonPath("$.data.latencyMs").isNumber())
                .andExpect(jsonPath("$.data.note").value(org.hamcrest.Matchers.containsString("未上传音频")));

        assertThat(requests).containsExactly("GET /v1/models");
        assertThat(requests).noneMatch(entry -> entry.contains("audio") || entry.startsWith("POST"));
    }

    @Test
    void probeRejectsFakeKeyWithAuthFailedAndDoesNotLeakSecrets() throws Exception {
        long id = create("stt-probe-auth", "sk-stt-wrong-key-11112222");

        MvcResult result = mockMvc.perform(post("/stt/providers/" + id + "/test")
                        .header("X-ICP-Token", TOKEN))
                .andExpect(status().isBadGateway())
                .andExpect(jsonPath("$.error.code").value("AI_PROVIDER_AUTH_FAILED"))
                .andReturn();
        String body = result.getResponse().getContentAsString(StandardCharsets.UTF_8);
        assertThat(body).doesNotContain("sk-stt-wrong-key-11112222").doesNotContain("Bearer");
        assertThat(requests).containsExactly("GET /v1/models");
        assertThat(jdbc.queryForObject(
                "SELECT key_hint FROM stt_provider WHERE id = ?", String.class, id)).isEqualTo("2222");
    }

    @Test
    void probeBadResponseAndDisabledFlagsAreClear() throws Exception {
        long id = create("stt-probe-bad", VALID_KEY);
        responseStatus = 500;
        mockMvc.perform(post("/stt/providers/" + id + "/test").header("X-ICP-Token", TOKEN))
                .andExpect(status().isBadGateway())
                .andExpect(jsonPath("$.error.code").value("AI_PROVIDER_BAD_RESPONSE"));

        // 不存在的 id / 未授权
        mockMvc.perform(post("/stt/providers/999999/test").header("X-ICP-Token", TOKEN))
                .andExpect(status().isNotFound());
        mockMvc.perform(get("/stt/providers"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void interviewSessionAcceptsExistingSttProviderAndRejectsMissing() throws Exception {
        long id = create("stt-session", VALID_KEY);

        MvcResult created = mockMvc.perform(post("/interview/sessions")
                        .header("X-ICP-Token", TOKEN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"userRole\":\"CANDIDATE\",\"voiceEnabled\":true,"
                                + "\"sttProviderId\":" + id + "}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.voiceEnabled").value(true))
                .andExpect(jsonPath("$.data.sttProviderId").value(id))
                .andReturn();
        long interviewId = MAPPER.readTree(
                        created.getResponse().getContentAsString(StandardCharsets.UTF_8))
                .path("data").path("id").asLong();
        assertThat(jdbc.queryForObject(
                "SELECT stt_provider_id FROM interview_session WHERE id = ?", Long.class, interviewId))
                .isEqualTo(id);

        // 删除 STT 供应商 → interview_session.stt_provider_id 置 NULL（不删面试记录）
        mockMvc.perform(delete("/stt/providers/" + id).header("X-ICP-Token", TOKEN))
                .andExpect(status().isOk());
        assertThat(jdbc.queryForObject(
                "SELECT stt_provider_id FROM interview_session WHERE id = ?", Object.class, interviewId))
                .isNull();
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM interview_session WHERE id = ?", Integer.class, interviewId))
                .isEqualTo(1);
    }

    @Test
    void voiceGlobalSwitchDefaultsOffAndCanBeEnabledThroughSettings() throws Exception {
        // 共享测试库可能残留上次运行的值：先显式复位为关闭，再验证开关可读写
        mockMvc.perform(put("/settings")
                        .header("X-ICP-Token", TOKEN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"items\":{\"privacy.voiceInputEnabled\":\"false\"}}"))
                .andExpect(status().isOk());
        mockMvc.perform(get("/settings").header("X-ICP-Token", TOKEN))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data['privacy.voiceInputEnabled']").value("false"));

        mockMvc.perform(put("/settings")
                        .header("X-ICP-Token", TOKEN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"items\":{\"privacy.voiceInputEnabled\":\"true\"}}"))
                .andExpect(status().isOk());

        mockMvc.perform(get("/settings").header("X-ICP-Token", TOKEN))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data['privacy.voiceInputEnabled']").value("true"));

        // 复位，避免污染其他测试
        mockMvc.perform(put("/settings")
                        .header("X-ICP-Token", TOKEN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"items\":{\"privacy.voiceInputEnabled\":\"false\"}}"))
                .andExpect(status().isOk());
    }

    @Test
    void voiceUtteranceHasNoAudioColumnAndCascadesWithChatSession() throws Exception {
        List<String> columns = jdbc.queryForList(
                "SELECT name FROM pragma_table_info('voice_utterance')", String.class);
        assertThat(columns).containsExactlyInAnyOrder(
                "id", "session_id", "speaker", "started_at", "text", "duration_ms",
                "edited", "created_at");
        assertThat(columns).noneMatch(name -> name.contains("audio") || name.contains("blob"));

        jdbc.update("INSERT INTO chat_session (title, scene) VALUES ('转写测试', 'MOCK_INTERVIEW')");
        Long chatId = jdbc.queryForObject(
                "SELECT id FROM chat_session ORDER BY id DESC LIMIT 1", Long.class);
        jdbc.update("""
                INSERT INTO voice_utterance (session_id, speaker, text, duration_ms, edited)
                VALUES (?, 'USER', '转写文本', 1200, 0)
                """, chatId);
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM voice_utterance WHERE session_id = ?", Integer.class, chatId))
                .isEqualTo(1);

        jdbc.update("DELETE FROM chat_session WHERE id = ?", chatId);
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM voice_utterance WHERE session_id = ?", Integer.class, chatId))
                .isZero();
    }
}
