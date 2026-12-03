package com.interviewcopilot.support;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

/**
 * 可复用的 AI 上游测试桩（TASK-028）。
 *
 * <p>只用 JDK 自带 {@link HttpServer}（不引入 mockwebserver），按路径自动识别协议：
 * <ul>
 *   <li>路径以 {@code /chat/completions} 结尾 → OpenAI 兼容</li>
 *   <li>路径以 {@code /v1/messages} 结尾 → Anthropic</li>
 *   <li>路径含 {@code :streamGenerateContent} → Gemini</li>
 *   <li>路径以 {@code /models} 结尾 → 模型列表（OpenAI / Anthropic / Gemini 通用）</li>
 * </ul>
 *
 * <p>每次请求都会记录到 {@link #requests()}，便于断言"探针是否只打了模型列表"等行为。
 * 端口绑定 0（随机），避免与开发者本机服务冲突。
 */
public class AiUpstreamStub implements AutoCloseable {

    /** 桩场景。 */
    public enum Scenario {
        /** 正常流：多段文本 + usage + 结束标记。 */
        NORMAL,
        /** 带推理片段（OpenAI reasoning_content / Anthropic thinking_delta）。 */
        REASONING,
        /** 正常文本但**不返回 usage**（用于验证本地估算）。 */
        NO_USAGE,
        /** 上游 401。 */
        AUTH_401,
        /** 上游 429 + Retry-After: 1。 */
        RATE_429,
        /** 上游 500。 */
        SERVER_500,
        /** 协议级错误事件（各协议各自的错误体）。 */
        ERROR_EVENT,
        /** 首包迟迟不返回（用于首包超时）。 */
        SLOW_FIRST_BYTE,
        /** 先给一块内容然后长时间静默（用于空闲超时/取消）。 */
        SLOW_STREAM,
        /** 模型列表返回 404（不支持 /models）。 */
        MODELS_UNSUPPORTED,
        /** 模型列表为空。 */
        MODELS_EMPTY
    }

    /** 一次请求记录。 */
    public record RecordedRequest(String path, String query, String method,
                                  Map<String, List<String>> headers, String body) {

        public String header(String name) {
            for (Map.Entry<String, List<String>> entry : headers.entrySet()) {
                if (entry.getKey().equalsIgnoreCase(name)) {
                    return entry.getValue().isEmpty() ? null : entry.getValue().get(0);
                }
            }
            return null;
        }
    }

    private static final String JSON = "application/json";
    private static final String SSE = "text/event-stream";

    private final HttpServer server;
    private final List<RecordedRequest> requests = new CopyOnWriteArrayList<>();
    private final Map<String, AtomicInteger> hits = new ConcurrentHashMap<>();
    private volatile Scenario scenario = Scenario.NORMAL;

    public AiUpstreamStub() throws IOException {
        this(Scenario.NORMAL);
    }

    public AiUpstreamStub(Scenario scenario) throws IOException {
        this.scenario = scenario;
        this.server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        this.server.createContext("/", this::handle);
        // 默认单线程会阻塞慢速用例，必须用线程池
        this.server.setExecutor(Executors.newFixedThreadPool(8));
        this.server.start();
    }

    public void scenario(Scenario scenario) {
        this.scenario = scenario;
    }

    public Scenario scenario() {
        return scenario;
    }

    /** 形如 {@code http://127.0.0.1:<port>}（不带路径）。 */
    public String baseUrl() {
        return "http://127.0.0.1:" + server.getAddress().getPort();
    }

    public List<RecordedRequest> requests() {
        return List.copyOf(requests);
    }

    public int hits(String pathFragment) {
        return requests.stream().filter(r -> r.path().contains(pathFragment)).toList().size();
    }

    public void reset() {
        requests.clear();
        hits.clear();
    }

    @Override
    public void close() {
        server.stop(0);
    }

    // ------------------------------------------------------------------

    private void handle(HttpExchange exchange) throws IOException {
        String path = exchange.getRequestURI().getPath();
        String query = exchange.getRequestURI().getQuery();
        String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
        requests.add(new RecordedRequest(path, query, exchange.getRequestMethod(),
                Map.copyOf(exchange.getRequestHeaders()), body));
        hits.computeIfAbsent(path, key -> new AtomicInteger()).incrementAndGet();

        try {
            if (path.endsWith("/models")) {
                handleModels(exchange);
                return;
            }
            if (path.contains("/chat/completions")) {
                handleOpenAi(exchange);
                return;
            }
            if (path.endsWith("/v1/messages")) {
                handleAnthropic(exchange);
                return;
            }
            if (path.contains(":streamGenerateContent")) {
                handleGemini(exchange);
                return;
            }
            fail(exchange, 404, "{\"error\":{\"message\":\"not found\"}}");
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            exchange.close();
        }
    }

    private void handleModels(HttpExchange exchange) throws IOException {
        if (scenario == Scenario.AUTH_401) {
            fail(exchange, 401, "{\"error\":{\"message\":\"invalid key\"}}");
            return;
        }
        if (scenario == Scenario.MODELS_UNSUPPORTED) {
            fail(exchange, 404, "{\"error\":{\"message\":\"not supported\"}}");
            return;
        }
        String path = exchange.getRequestURI().getPath();
        String payload;
        boolean gemini = path.contains("gemini") || path.contains("v1beta");
        if (scenario == Scenario.MODELS_EMPTY) {
            payload = gemini ? "{\"models\":[]}" : "{\"data\":[]}";
        } else if (gemini) {
            payload = "{\"models\":[{\"name\":\"models/gemini-2.5-pro\"}]}";
        } else {
            payload = "{\"data\":[{\"id\":\"stub-model-a\"},{\"id\":\"stub-model-b\"}]}";
        }
        respond(exchange, 200, JSON, payload);
    }

    // ---- OpenAI 兼容 ----

    private void handleOpenAi(HttpExchange exchange) throws IOException, InterruptedException {
        switch (scenario) {
            case AUTH_401 -> {
                fail(exchange, 401, "{\"error\":{\"message\":\"invalid key\"}}");
                return;
            }
            case RATE_429 -> {
                exchange.getResponseHeaders().add("Retry-After", "1");
                fail(exchange, 429, "{\"error\":{\"message\":\"rate limited\"}}");
                return;
            }
            case SERVER_500 -> {
                fail(exchange, 500, "{\"error\":{\"message\":\"boom\"}}");
                return;
            }
            case SLOW_FIRST_BYTE -> {
                Thread.sleep(4_000);
                fail(exchange, 500, "{\"error\":{\"message\":\"too late\"}}");
                return;
            }
            default -> { }
        }

        stream(exchange, out -> {
            if (scenario == Scenario.ERROR_EVENT) {
                write(out, "data: {\"error\":{\"message\":\"bad upstream payload\"}}");
                return;
            }
            if (scenario == Scenario.SLOW_STREAM) {
                write(out, "data: {\"choices\":[{\"delta\":{\"content\":\"partial\"}}]}");
                Thread.sleep(4_000);
                return;
            }
            if (scenario == Scenario.REASONING) {
                write(out, "data: {\"choices\":[{\"delta\":{\"reasoning_content\":\"先分析\"}}]}");
            }
            write(out, "data: {\"choices\":[{\"delta\":{\"content\":\"JVM\"}}]}");
            write(out, "data: {\"choices\":[{\"delta\":{\"content\":\" 内存模型\"}}]}");
            if (scenario != Scenario.NO_USAGE) {
                write(out, "data: {\"choices\":[{\"delta\":{},\"finish_reason\":\"stop\"}],"
                        + "\"usage\":{\"prompt_tokens\":20,\"completion_tokens\":8}}");
            } else {
                write(out, "data: {\"choices\":[{\"delta\":{},\"finish_reason\":\"stop\"}]}");
            }
            write(out, "data: [DONE]");
        });
    }

    // ---- Anthropic ----

    private void handleAnthropic(HttpExchange exchange) throws IOException, InterruptedException {
        switch (scenario) {
            case AUTH_401 -> {
                fail(exchange, 401, "{\"type\":\"error\",\"error\":{\"type\":\"authentication_error\"}}");
                return;
            }
            case RATE_429 -> {
                exchange.getResponseHeaders().add("Retry-After", "1");
                fail(exchange, 429, "{\"type\":\"error\",\"error\":{\"type\":\"rate_limit_error\"}}");
                return;
            }
            case SERVER_500 -> {
                fail(exchange, 500, "{\"type\":\"error\",\"error\":{\"type\":\"api_error\"}}");
                return;
            }
            case SLOW_FIRST_BYTE -> {
                Thread.sleep(4_000);
                fail(exchange, 500, "{\"type\":\"error\"}");
                return;
            }
            default -> { }
        }

        stream(exchange, out -> {
            if (scenario == Scenario.ERROR_EVENT) {
                write(out, "event: error\ndata: {\"type\":\"error\",\"error\":{\"type\":\"invalid_request_error\"}}");
                return;
            }
            if (scenario == Scenario.SLOW_STREAM) {
                write(out, "event: content_block_delta\ndata: {\"type\":\"content_block_delta\","
                        + "\"delta\":{\"type\":\"text_delta\",\"text\":\"partial\"}}");
                Thread.sleep(4_000);
                return;
            }
            if (scenario == Scenario.NO_USAGE) {
                write(out, "event: message_start\ndata: {\"type\":\"message_start\",\"message\":{}}");
            } else {
                write(out, "event: message_start\ndata: {\"type\":\"message_start\","
                        + "\"message\":{\"usage\":{\"input_tokens\":25}}}");
            }
            if (scenario == Scenario.REASONING) {
                write(out, "event: content_block_delta\ndata: {\"type\":\"content_block_delta\","
                        + "\"delta\":{\"type\":\"thinking_delta\",\"thinking\":\"先分析\"}}");
            }
            write(out, "event: content_block_delta\ndata: {\"type\":\"content_block_delta\","
                    + "\"delta\":{\"type\":\"text_delta\",\"text\":\"JVM\"}}");
            write(out, "event: content_block_delta\ndata: {\"type\":\"content_block_delta\","
                    + "\"delta\":{\"type\":\"text_delta\",\"text\":\" 内存模型\"}}");
            if (scenario != Scenario.NO_USAGE) {
                write(out, "event: message_delta\ndata: {\"type\":\"message_delta\","
                        + "\"usage\":{\"output_tokens\":9}}");
            }
            write(out, "event: message_stop\ndata: {\"type\":\"message_stop\"}");
        });
    }

    // ---- Gemini ----

    private void handleGemini(HttpExchange exchange) throws IOException, InterruptedException {
        switch (scenario) {
            case AUTH_401 -> {
                fail(exchange, 401, "{\"error\":{\"code\":401,\"message\":\"API key not valid\"}}");
                return;
            }
            case RATE_429 -> {
                exchange.getResponseHeaders().add("Retry-After", "1");
                fail(exchange, 429, "{\"error\":{\"code\":429,\"status\":\"RESOURCE_EXHAUSTED\"}}");
                return;
            }
            case SERVER_500 -> {
                fail(exchange, 500, "{\"error\":{\"code\":500,\"status\":\"INTERNAL\"}}");
                return;
            }
            case SLOW_FIRST_BYTE -> {
                Thread.sleep(4_000);
                fail(exchange, 500, "{\"error\":{\"code\":500}}");
                return;
            }
            default -> { }
        }

        stream(exchange, out -> {
            if (scenario == Scenario.ERROR_EVENT) {
                write(out, "data: {\"promptFeedback\":{\"blockReason\":\"SAFETY\"}}");
                return;
            }
            if (scenario == Scenario.SLOW_STREAM) {
                write(out, "data: {\"candidates\":[{\"content\":{\"parts\":[{\"text\":\"partial\"}]}}]}");
                Thread.sleep(4_000);
                return;
            }
            write(out, "data: {\"candidates\":[{\"content\":{\"parts\":[{\"text\":\"JVM\"}]}}]}");
            write(out, "data: {\"candidates\":[{\"content\":{\"parts\":[{\"text\":\" 内存模型\"}]}}]}");
            if (scenario != Scenario.NO_USAGE) {
                write(out, "data: {\"candidates\":[{\"content\":{\"parts\":[]},\"finishReason\":\"STOP\"}],"
                        + "\"usageMetadata\":{\"promptTokenCount\":20,\"candidatesTokenCount\":8}}");
            } else {
                write(out, "data: {\"candidates\":[{\"content\":{\"parts\":[]},\"finishReason\":\"STOP\"}]}");
            }
        });
    }

    // ---- 基础设施 ----

    /** 流式响应体写入器。 */
    private interface StreamBody {
        void write(OutputStream out) throws IOException, InterruptedException;
    }

    private void stream(HttpExchange exchange, StreamBody body) throws IOException {
        exchange.getResponseHeaders().add("Content-Type", SSE + ";charset=UTF-8");
        exchange.getResponseHeaders().add("Cache-Control", "no-cache");
        exchange.sendResponseHeaders(200, 0);
        try (OutputStream out = exchange.getResponseBody()) {
            body.write(out);
            out.flush();
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        } catch (IOException clientGone) {
            // 客户端取消会关闭连接，属预期
        }
    }

    private static void write(OutputStream out, String block) throws IOException {
        out.write((block + "\n\n").getBytes(StandardCharsets.UTF_8));
        out.flush();
    }

    private static void respond(HttpExchange exchange, int status, String contentType, String payload)
            throws IOException {
        byte[] bytes = payload.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().add("Content-Type", contentType + ";charset=UTF-8");
        exchange.sendResponseHeaders(status, bytes.length);
        try (OutputStream out = exchange.getResponseBody()) {
            out.write(bytes);
        }
    }

    private static void fail(HttpExchange exchange, int status, String payload) throws IOException {
        respond(exchange, status, JSON, payload);
        exchange.close();
    }
}
