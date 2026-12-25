package com.interviewcopilot.stt;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Stream;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.interviewcopilot.support.StubCredentialService;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

/**
 * IT-VOICE-001：`POST /voice/stt` 转写接口（TASK-085）。
 *
 * <p>覆盖：正常转写（multipart 契约、文本/时长返回）、SAVE 留存落库、DISCARD 不落库、
 * 仅 providerId 不落库、超限 413、不支持格式 415、损坏 422、无凭据 409、禁用 409、
 * 上游 401/429/500/坏 JSON/超时、会话不存在/已结束、未授权、音频零落盘断言。
 */
@SpringBootTest(properties = {
        "spring.main.allow-bean-definition-overriding=true",
        "app.stt.timeout-ms=800"
})
@AutoConfigureMockMvc
@Import(StubCredentialService.Config.class)
class VoiceSttEndpointTest {

    private static final String TOKEN = "test-local-token-0123456789abcdef";
    private static final String VALID_KEY = "sk-stt-voice-key-12345678";
    private static final ObjectMapper MAPPER = new ObjectMapper();

    private static HttpServer stub;
    private static String baseUrl;
    private static final AtomicInteger hits = new AtomicInteger();
    private static final List<String> requests = new CopyOnWriteArrayList<>();
    private static volatile String mode = "normal";
    private static volatile String expectedKey = VALID_KEY;
    private static volatile String lastBody = "";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private StubCredentialService credentials;

    @Value("${app.data-dir}")
    private String dataDir;

    @BeforeAll
    static void startStub() throws IOException {
        stub = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        stub.createContext("/", VoiceSttEndpointTest::handle);
        stub.setExecutor(Executors.newFixedThreadPool(4));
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
        hits.incrementAndGet();
        String method = exchange.getRequestMethod();
        String path = exchange.getRequestURI().getPath();
        String auth = exchange.getRequestHeaders().getFirst("Authorization");
        String contentType = exchange.getRequestHeaders().getFirst("Content-Type");
        byte[] body = exchange.getRequestBody().readAllBytes();
        lastBody = new String(body, StandardCharsets.ISO_8859_1);
        requests.add(method + " " + path + " ct=" + (contentType == null ? "" : contentType.split(";")[0]));

        if (!"POST".equals(method) || !path.endsWith("/audio/transcriptions")) {
            respond(exchange, 404, "{}", null);
            return;
        }
        if ("auth".equals(mode) || !("Bearer " + expectedKey).equals(auth)) {
            respond(exchange, 401, "{\"error\":\"bad key\"}", null);
            return;
        }
        switch (mode) {
            case "rate" -> respond(exchange, 429, "{}", null);
            case "error500" -> respond(exchange, 500, "{}", null);
            case "badjson" -> respond(exchange, 200, "<html>not json</html>", null);
            case "missingtext" -> respond(exchange, 200, "{\"language\":\"zh\"}", null);
            case "timeout" -> {
                try {
                    Thread.sleep(1600);
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                }
                respond(exchange, 200, "{\"text\":\"太晚了\"}", null);
            }
            default -> respond(exchange, 200,
                    "{\"text\":\"请介绍 Redis 缓存经验\",\"language\":\"zh\",\"duration\":2.5}",
                    "req-stt-1");
        }
    }

    private static void respond(HttpExchange exchange, int status, String body, String requestId)
            throws IOException {
        if (requestId != null) {
            exchange.getResponseHeaders().add("x-request-id", requestId);
        }
        exchange.getResponseHeaders().add("Content-Type", "application/json");
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        exchange.sendResponseHeaders(status, bytes.length);
        exchange.getResponseBody().write(bytes);
        exchange.close();
    }

    @AfterEach
    void clean() throws IOException {
        mode = "normal";
        expectedKey = VALID_KEY;
        hits.set(0);
        requests.clear();
        lastBody = "";
        jdbc.update("UPDATE interview_session SET stt_provider_id = NULL");
        jdbc.update("DELETE FROM voice_utterance");
        jdbc.update("DELETE FROM interview_session");
        jdbc.update("DELETE FROM answer_evidence");
        jdbc.update("DELETE FROM chat_message");
        jdbc.update("DELETE FROM chat_session");
        jdbc.update("DELETE FROM stt_provider");
        credentials.reset();
    }

    // ---------- helpers ----------

    private static byte[] wav(int size) {
        byte[] data = new byte[size];
        data[0] = 'R';
        data[1] = 'I';
        data[2] = 'F';
        data[3] = 'F';
        data[8] = 'W';
        data[9] = 'A';
        data[10] = 'V';
        data[11] = 'E';
        if (size > 16) {
            data[14] = 'f';
            data[15] = 'm';
            data[16] = 't';
            data[17] = ' ';
        }
        return data;
    }

    private static byte[] webm(int size) {
        byte[] data = wav(size);
        data[0] = 0x1A;
        data[1] = 0x45;
        data[2] = (byte) 0xDF;
        data[3] = (byte) 0xA3;
        return data;
    }

    private long createProvider(String apiKey) throws Exception {
        String code = "stt-voice-" + UUID.randomUUID().toString().substring(0, 8);
        String key = apiKey == null ? "" : ",\"apiKey\":\"" + apiKey + "\"";
        MvcResult result = mockMvc.perform(post("/stt/providers")
                        .header("X-ICP-Token", TOKEN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"code\":\"" + code + "\",\"name\":\"语音测试 STT\",\"protocol\":\"OPENAI_STT\","
                                + "\"baseUrl\":\"" + baseUrl + "\",\"language\":\"zh\"" + key + "}"))
                .andExpect(status().isOk())
                .andReturn();
        return MAPPER.readTree(result.getResponse().getContentAsString(StandardCharsets.UTF_8))
                .path("data").path("id").asLong();
    }

    private long[] createInterview(long providerId, String retention) throws Exception {
        MvcResult result = mockMvc.perform(post("/interview/sessions")
                        .header("X-ICP-Token", TOKEN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"userRole\":\"CANDIDATE\",\"transcriptRetention\":\"" + retention
                                + "\",\"voiceEnabled\":true,\"plannedTurns\":2,\"sttProviderId\":" + providerId + "}"))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode data = MAPPER.readTree(result.getResponse().getContentAsString(StandardCharsets.UTF_8))
                .path("data");
        return new long[] {data.path("id").asLong(), data.path("sessionId").asLong()};
    }

    private MockHttpServletRequestBuilder stt(MockMultipartFile file) {
        MockHttpServletRequestBuilder builder = multipart("/voice/stt").file(file);
        builder.header("X-ICP-Token", TOKEN);
        return builder;
    }

    private JsonNode ok(MockHttpServletRequestBuilder builder) throws Exception {
        MvcResult result = mockMvc.perform(builder).andExpect(status().isOk()).andReturn();
        JsonNode root = MAPPER.readTree(result.getResponse().getContentAsString(StandardCharsets.UTF_8));
        assertThat(root.path("success").asBoolean()).isTrue();
        return root.path("data");
    }

    private void expectError(MockHttpServletRequestBuilder builder, int status, String code)
            throws Exception {
        mockMvc.perform(builder)
                .andExpect(status().is(status))
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.error.code").value(code));
    }

    private List<String> audioFilesInDataDir() throws IOException {
        Path root = Path.of(dataDir);
        if (!Files.exists(root)) {
            return List.of();
        }
        try (Stream<Path> stream = Files.walk(root)) {
            return stream.filter(Files::isRegularFile)
                    .map(path -> path.getFileName().toString().toLowerCase())
                    .filter(name -> name.endsWith(".webm") || name.endsWith(".wav")
                            || name.endsWith(".ogg") || name.endsWith(".mp3")
                            || name.endsWith(".m4a") || name.endsWith(".mp4"))
                    .toList();
        }
    }

    // ---------- tests ----------

    @Test
    void transcribesAudioPersistsUtteranceForSaveSessionAndNeverWritesAudioToDisk() throws Exception {
        long providerId = createProvider(VALID_KEY);
        long[] ids = createInterview(providerId, "SAVE");
        long interviewId = ids[0];
        long chatSessionId = ids[1];
        byte[] audioBytes = webm(2048);

        JsonNode data = ok(stt(new MockMultipartFile("audio", "round1.webm", "audio/webm", audioBytes))
                .param("interviewId", String.valueOf(interviewId)));

        assertThat(data.path("text").asText()).isEqualTo("请介绍 Redis 缓存经验");
        assertThat(data.path("language").asText()).isEqualTo("zh");
        assertThat(data.path("durationMs").asLong()).isEqualTo(2500L);
        assertThat(data.path("persisted").asBoolean()).isTrue();
        assertThat(data.path("utteranceId").asLong()).isPositive();
        assertThat(data.path("providerRequestId").asText()).isEqualTo("req-stt-1");

        // SAVE：voice_utterance 写入 chat_session 维度、USER、文本、时长、edited=0
        List<java.util.Map<String, Object>> rows = jdbc.queryForList(
                "SELECT * FROM voice_utterance WHERE session_id = ?", chatSessionId);
        assertThat(rows).hasSize(1);
        assertThat(rows.get(0).get("speaker")).isEqualTo("USER");
        assertThat(rows.get(0).get("text")).isEqualTo("请介绍 Redis 缓存经验");
        assertThat(((Number) rows.get(0).get("duration_ms")).intValue()).isEqualTo(2500);
        assertThat(((Number) rows.get(0).get("edited")).intValue()).isZero();

        // 音频不落盘：数据目录无任何音频文件
        assertThat(audioFilesInDataDir()).isEmpty();
        // 数据库无音频列
        List<String> columns = jdbc.queryForList(
                "SELECT name FROM pragma_table_info('voice_utterance')", String.class);
        assertThat(columns).noneMatch(name -> name.contains("audio") || name.contains("blob"));

        // 上游请求契约：POST /audio/transcriptions，multipart，含 model=whisper-1 与 file 音频，Bearer Key
        assertThat(requests).containsExactly("POST /v1/audio/transcriptions ct=multipart/form-data");
        assertThat(lastBody)
                .contains("name=\"model\"\r\n\r\nwhisper-1")
                .contains("name=\"response_format\"\r\n\r\njson")
                .contains("name=\"language\"\r\n\r\nzh")
                .contains("name=\"file\"; filename=\"round1.webm\"")
                .contains("Content-Type: audio/webm")
                .contains("\u001aE");
        assertThat(hits.get()).isEqualTo(1);
    }

    @Test
    void discardSessionDoesNotPersistTranscriptionAndStillReturnsText() throws Exception {
        long providerId = createProvider(VALID_KEY);
        long[] ids = createInterview(providerId, "DISCARD");
        long interviewId = ids[0];

        JsonNode data = ok(stt(new MockMultipartFile("audio", "round1.wav", "audio/wav", wav(1024)))
                .param("interviewId", String.valueOf(interviewId)));

        assertThat(data.path("text").asText()).isEqualTo("请介绍 Redis 缓存经验");
        assertThat(data.path("persisted").asBoolean()).isFalse();
        assertThat(data.has("utteranceId")).isFalse();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM voice_utterance", Integer.class)).isZero();
        assertThat(requests).containsExactly("POST /v1/audio/transcriptions ct=multipart/form-data");
    }

    @Test
    void providerOnlyTranscriptionWorksWithoutPersisting() throws Exception {
        long providerId = createProvider(VALID_KEY);

        JsonNode data = ok(stt(new MockMultipartFile("audio", "a.wav", "audio/wav", wav(1024)))
                .param("providerId", String.valueOf(providerId)));

        assertThat(data.path("text").asText()).isEqualTo("请介绍 Redis 缓存经验");
        assertThat(data.path("persisted").asBoolean()).isFalse();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM voice_utterance", Integer.class)).isZero();
    }

    @Test
    void missingCredentialReturns409WithoutCallingUpstream() throws Exception {
        long providerId = createProvider(null);

        expectError(stt(new MockMultipartFile("audio", "a.wav", "audio/wav", wav(1024)))
                .param("providerId", String.valueOf(providerId)), 409, "CONFIG_KEY_UNAVAILABLE");
        assertThat(hits.get()).isZero();
        assertThat(requests).isEmpty();
    }

    @Test
    void disabledProviderReturns409AndDoesNotCallUpstream() throws Exception {
        long providerId = createProvider(VALID_KEY);
        mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                        .put("/stt/providers/" + providerId)
                        .header("X-ICP-Token", TOKEN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"enabled\":false}"))
                .andExpect(status().isOk());

        expectError(stt(new MockMultipartFile("audio", "a.wav", "audio/wav", wav(1024)))
                .param("providerId", String.valueOf(providerId)), 409, "AI_PROVIDER_DISABLED");
        assertThat(hits.get()).isZero();
    }

    @Test
    void oversizedAudioReturns413AndDoesNotCallUpstream() throws Exception {
        long providerId = createProvider(VALID_KEY);
        byte[] tooLarge = wav(5 * 1024 * 1024 + 1);

        expectError(stt(new MockMultipartFile("audio", "big.wav", "audio/wav", tooLarge))
                .param("providerId", String.valueOf(providerId)), 413, "DOC_TOO_LARGE");
        assertThat(hits.get()).isZero();
    }

    @Test
    void unsupportedMimeReturns415AndCorruptedBytesReturn422() throws Exception {
        long providerId = createProvider(VALID_KEY);

        expectError(stt(new MockMultipartFile("audio", "a.flac", "audio/flac", wav(1024)))
                .param("providerId", String.valueOf(providerId)), 415, "DOC_UNSUPPORTED_TYPE");

        throwOnTest(() -> expectError(stt(new MockMultipartFile(
                "audio", "bad.wav", "audio/wav", "not-a-wav-file-at-all".getBytes(StandardCharsets.UTF_8)))
                .param("providerId", String.valueOf(providerId)), 422, "PROFILE_PARSE_FAILED"));
        assertThat(hits.get()).isZero();
    }

    @Test
    void emptyAudioAndBadSpeakerAreRejectedBeforeUpstream() throws Exception {
        long providerId = createProvider(VALID_KEY);

        expectError(stt(new MockMultipartFile("audio", "empty.wav", "audio/wav", new byte[0]))
                .param("providerId", String.valueOf(providerId)), 400, "COMMON_VALIDATION_FAILED");
        expectError(stt(new MockMultipartFile("audio", "a.wav", "audio/wav", wav(1024)))
                .param("providerId", String.valueOf(providerId))
                .param("speaker", "AI"), 400, "COMMON_VALIDATION_FAILED");
        // 未指定 provider（也无所属面试会话）
        expectError(stt(new MockMultipartFile("audio", "a.wav", "audio/wav", wav(1024))),
                400, "COMMON_VALIDATION_FAILED");
        assertThat(hits.get()).isZero();
    }

    @Test
    void upstreamAuthRateLimitBadResponseAndInvalidJsonMapToStableErrors() throws Exception {
        long providerId = createProvider(VALID_KEY);

        mode = "auth";
        expectError(stt(new MockMultipartFile("audio", "a.wav", "audio/wav", wav(1024)))
                .param("providerId", String.valueOf(providerId)), 502, "AI_PROVIDER_AUTH_FAILED");

        mode = "rate";
        expectError(stt(new MockMultipartFile("audio", "a.wav", "audio/wav", wav(1024)))
                .param("providerId", String.valueOf(providerId)), 429, "AI_PROVIDER_RATE_LIMITED");

        mode = "error500";
        expectError(stt(new MockMultipartFile("audio", "a.wav", "audio/wav", wav(1024)))
                .param("providerId", String.valueOf(providerId)), 502, "AI_PROVIDER_BAD_RESPONSE");

        mode = "badjson";
        expectError(stt(new MockMultipartFile("audio", "a.wav", "audio/wav", wav(1024)))
                .param("providerId", String.valueOf(providerId)), 502, "AI_PROVIDER_BAD_RESPONSE");

        mode = "missingtext";
        expectError(stt(new MockMultipartFile("audio", "a.wav", "audio/wav", wav(1024)))
                .param("providerId", String.valueOf(providerId)), 502, "AI_PROVIDER_BAD_RESPONSE");

        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM voice_utterance", Integer.class)).isZero();
    }

    @Test
    void upstreamTimeoutReturns504AndDoesNotPersist() throws Exception {
        long providerId = createProvider(VALID_KEY);
        mode = "timeout";

        expectError(stt(new MockMultipartFile("audio", "a.wav", "audio/wav", wav(1024)))
                .param("providerId", String.valueOf(providerId)), 504, "AI_PROVIDER_TIMEOUT");
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM voice_utterance", Integer.class)).isZero();
    }

    @Test
    void interviewMustExistBeActiveAndMatchProviderChecks() throws Exception {
        long providerId = createProvider(VALID_KEY);

        expectError(stt(new MockMultipartFile("audio", "a.wav", "audio/wav", wav(1024)))
                .param("interviewId", "999999"), 404, "COMMON_NOT_FOUND");

        long[] ids = createInterview(providerId, "SAVE");
        mockMvc.perform(post("/interview/sessions/" + ids[0] + "/finish")
                        .header("X-ICP-Token", TOKEN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isOk());
        expectError(stt(new MockMultipartFile("audio", "a.wav", "audio/wav", wav(1024)))
                .param("interviewId", String.valueOf(ids[0])), 409, "INTERVIEW_SESSION_CLOSED");
        assertThat(hits.get()).isZero();
    }

    @Test
    void requiresLocalToken() throws Exception {
        mockMvc.perform(multipart("/voice/stt")
                        .file(new MockMultipartFile("audio", "a.wav", "audio/wav", wav(1024))))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error.code").value("SECURITY_UNAUTHORIZED"));
    }

    /** 让 lambda 内的受检异常在断言失败时直接以测试错误抛出。 */
    private static void throwOnTest(ThrowingRunnable runnable) throws Exception {
        runnable.run();
    }

    @FunctionalInterface
    private interface ThrowingRunnable {
        void run() throws Exception;
    }
}
