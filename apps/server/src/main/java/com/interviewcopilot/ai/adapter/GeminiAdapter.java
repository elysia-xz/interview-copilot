package com.interviewcopilot.ai.adapter;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import java.util.stream.Stream;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.interviewcopilot.ai.TimeoutPolicy;
import com.interviewcopilot.ai.adapter.gemini.GeminiErrorMapper;
import com.interviewcopilot.ai.adapter.gemini.GeminiRequestBuilder;
import com.interviewcopilot.ai.adapter.gemini.GeminiSseParser;
import com.interviewcopilot.ai.adapter.model.AiChatRequest;
import com.interviewcopilot.ai.adapter.model.AiProviderException;
import com.interviewcopilot.ai.adapter.model.AiStreamEvent;
import com.interviewcopilot.ai.adapter.model.CancellationToken;
import com.interviewcopilot.ai.adapter.model.ProbeResult;
import com.interviewcopilot.ai.adapter.model.ProviderRuntimeConfig;
import com.interviewcopilot.ai.adapter.model.RemoteModel;
import com.interviewcopilot.common.error.ErrorCode;

/**
 * Gemini 协议适配器（TASK-022）。
 *
 * <p>端点：{@code POST {baseUrl}/models/{model}:streamGenerateContent?alt=sse}；
 * 鉴权 {@code x-goog-api-key}（Key 不进 URL）。
 * 复用 TASK-019 的超时/取消基础设施。
 *
 * <p>与 OpenAI/Anthropic 的差异：
 * <ul>
 *   <li>每个 {@code data:} 是**完整响应**而非 delta；</li>
 *   <li>无 {@code [DONE]}，靠 {@code finishReason} 与连接关闭判断结束；</li>
 *   <li>内容安全拦截需如实映射（{@code SAFETY} 等），不做绕过。</li>
 * </ul>
 */
@Component
public class GeminiAdapter implements AiProtocolAdapter {

    private static final Logger log = LoggerFactory.getLogger(GeminiAdapter.class);

    private final HttpClient httpClient;
    private final ObjectMapper objectMapper;
    private final GeminiRequestBuilder requestBuilder;
    private final TimeoutPolicy timeoutPolicy;

    public GeminiAdapter(ObjectMapper objectMapper, TimeoutPolicy timeoutPolicy) {
        this.objectMapper = objectMapper;
        this.timeoutPolicy = timeoutPolicy;
        this.requestBuilder = new GeminiRequestBuilder(objectMapper);
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofMillis(timeoutPolicy.connectTimeoutMs()))
                .build();
    }

    @Override
    public ProviderProtocol protocol() {
        return ProviderProtocol.GEMINI;
    }

    @Override
    public void streamChat(
            ProviderRuntimeConfig cfg,
            AiChatRequest request,
            Consumer<AiStreamEvent> sink,
            CancellationToken ct) {

        URI uri = URI.create(GeminiRequestBuilder.streamUrl(cfg.baseUrl(), cfg.modelKey()));
        String body = requestBuilder.buildBody(cfg, request);
        Map<String, String> headers = requestBuilder.buildHeaders(cfg);

        HttpRequest.Builder builder = HttpRequest.newBuilder(uri)
                .POST(HttpRequest.BodyPublishers.ofString(body))
                .timeout(Duration.ofMillis(timeoutPolicy.totalTimeoutMs()));
        headers.forEach(builder::header);

        AtomicReference<Stream<String>> bodyStream = new AtomicReference<>();
        AtomicBoolean aborted = new AtomicBoolean(false);
        AtomicReference<AiProviderException> abortReason = new AtomicReference<>();
        long startedAt = System.currentTimeMillis();
        AtomicReference<Long> lastActivity = new AtomicReference<>(startedAt);

        ct.onCancel(() -> {
            aborted.set(true);
            closeQuietly(bodyStream.get());
        });

        HttpResponse<Stream<String>> response;
        try {
            CompletableFuture<HttpResponse<Stream<String>>> future =
                    httpClient.sendAsync(builder.build(), HttpResponse.BodyHandlers.ofLines());
            response = future.get(timeoutPolicy.firstByteTimeoutMs(), TimeUnit.MILLISECONDS);
        } catch (java.util.concurrent.TimeoutException timeout) {
            throw new AiProviderException(ErrorCode.AI_PROVIDER_TIMEOUT, true, null, null);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new AiProviderException(ErrorCode.AI_PROVIDER_TIMEOUT, true, null, null);
        } catch (Exception error) {
            throw GeminiErrorMapper.fromNetworkError(error.getClass().getSimpleName());
        }

        Stream<String> lines = response.body();
        bodyStream.set(lines);

        if (response.statusCode() != 200) {
            String snippet = readSnippet(lines);
            Long retryAfter = parseRetryAfter(response.headers().firstValue("Retry-After").orElse(null));
            throw GeminiErrorMapper.fromStatus(response.statusCode(), snippet, retryAfter);
        }

        GeminiSseParser parser = new GeminiSseParser(objectMapper, () ->
                log.warn("gemini content blocked by safety policy after partial output; "
                        + "completing with finishReason=stop (blocked={})", true));
        Thread watchdog = startWatchdog(aborted, abortReason, lastActivity, startedAt, bodyStream);

        try {
            Iterator<String> iterator = lines.iterator();
            while (true) {
                if (aborted.get()) {
                    if (abortReason.get() != null) {
                        throw abortReason.get();
                    }
                    return;
                }
                boolean hasNext;
                try {
                    hasNext = iterator.hasNext();
                } catch (RuntimeException streamError) {
                    if (aborted.get() && abortReason.get() != null) {
                        throw abortReason.get();
                    }
                    if (ct.isCancelled()) {
                        return;
                    }
                    throw new AiProviderException(ErrorCode.AI_STREAM_INTERRUPTED, false, null, null);
                }
                if (!hasNext) {
                    break;
                }
                String line = iterator.next();
                lastActivity.set(System.currentTimeMillis());
                if (ct.isCancelled()) {
                    return;
                }
                parser.feed(line, sink);
                if (parser.isDone()) {
                    if (parser.blocked()) {
                        log.warn("gemini stream finished with blocked reason={}", parser.blockedReason());
                    }
                    return;
                }
            }
            // 连接关闭但未见 finishReason
            parser.finishIfNeeded(sink);
        } catch (AiProviderException error) {
            throw error;
        } catch (RuntimeException unexpected) {
            if (aborted.get() && abortReason.get() != null) {
                throw abortReason.get();
            }
            if (ct.isCancelled()) {
                return;
            }
            throw new AiProviderException(ErrorCode.AI_STREAM_INTERRUPTED, false, null, null);
        } finally {
            watchdog.interrupt();
            closeQuietly(lines);
        }
    }

    private Thread startWatchdog(
            AtomicBoolean aborted,
            AtomicReference<AiProviderException> abortReason,
            AtomicReference<Long> lastActivity,
            long startedAt,
            AtomicReference<Stream<String>> bodyStream) {
        Thread thread = new Thread(() -> {
            while (!Thread.currentThread().isInterrupted()) {
                try {
                    Thread.sleep(250);
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                    return;
                }
                long now = System.currentTimeMillis();
                if (now - lastActivity.get() > timeoutPolicy.idleTimeoutMs()
                        || now - startedAt > timeoutPolicy.totalTimeoutMs()) {
                    abortReason.set(new AiProviderException(
                            ErrorCode.AI_PROVIDER_TIMEOUT, true, null, null));
                    aborted.set(true);
                    closeQuietly(bodyStream.get());
                    return;
                }
            }
        }, "icp-gemini-watchdog");
        thread.setDaemon(true);
        thread.start();
        return thread;
    }

    private static void closeQuietly(Stream<String> stream) {
        if (stream == null) {
            return;
        }
        try {
            stream.close();
        } catch (RuntimeException ignored) {
            // 忽略
        }
    }

    private String readSnippet(Stream<String> lines) {
        StringBuilder snippet = new StringBuilder();
        try (lines) {
            Iterator<String> iterator = lines.iterator();
            while (iterator.hasNext() && snippet.length() < 2000) {
                snippet.append(iterator.next());
            }
        } catch (RuntimeException ignored) {
            // 无报文
        }
        return snippet.toString();
    }

    private static Long parseRetryAfter(String headerValue) {
        if (headerValue == null || headerValue.isBlank()) {
            return null;
        }
        try {
            return (long) Math.max(0, Double.parseDouble(headerValue.trim()) * 1000);
        } catch (NumberFormatException ignored) {
            return null;
        }
    }

    @Override
    public ProbeResult testConnection(ProviderRuntimeConfig cfg) {
        long startedAt = System.currentTimeMillis();
        try {
            List<RemoteModel> models = listModels(cfg);
            return ProbeResult.ok(System.currentTimeMillis() - startedAt,
                    models.stream().map(RemoteModel::modelKey).toList());
        } catch (AiProviderException error) {
            if (error.errorCode() == ErrorCode.AI_PROVIDER_AUTH_FAILED
                    || error.errorCode() == ErrorCode.AI_PROVIDER_RATE_LIMITED) {
                throw error;
            }
            log.debug("gemini model list probe failed: {}", error.summary());
            throw new AiProviderException(
                    ErrorCode.AI_PROVIDER_BAD_RESPONSE, false, error.upstreamStatus(), null);
        }
    }

    @Override
    public List<RemoteModel> listModels(ProviderRuntimeConfig cfg) {
        URI uri = URI.create(GeminiRequestBuilder.modelsUrl(cfg.baseUrl()));
        Map<String, String> headers = requestBuilder.buildHeaders(cfg);

        HttpRequest.Builder builder = HttpRequest.newBuilder(uri)
                .GET()
                .timeout(Duration.ofMillis(timeoutPolicy.firstByteTimeoutMs()));
        headers.forEach((name, value) -> {
            if (!"Accept".equalsIgnoreCase(name)) {
                builder.header(name, value);
            }
        });
        builder.header("Accept", "application/json");

        HttpResponse<String> response;
        try {
            response = httpClient.send(builder.build(), HttpResponse.BodyHandlers.ofString());
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new AiProviderException(ErrorCode.AI_PROVIDER_TIMEOUT, true, null, null);
        } catch (Exception error) {
            throw GeminiErrorMapper.fromNetworkError(error.getClass().getSimpleName());
        }

        if (response.statusCode() != 200) {
            throw GeminiErrorMapper.fromStatus(response.statusCode(), response.body(), null);
        }

        List<RemoteModel> models = new ArrayList<>();
        try {
            JsonNode root = objectMapper.readTree(response.body());
            JsonNode data = root.path("models");
            if (!data.isArray()) {
                throw new AiProviderException(ErrorCode.AI_PROVIDER_BAD_RESPONSE, false, null, null);
            }
            for (JsonNode node : data) {
                String name = node.path("name").asText(null);
                if (name == null || name.isBlank()) {
                    continue;
                }
                // Gemini 返回 models/gemini-2.5-pro，入库前必须剥离前缀
                String key = name.startsWith("models/") ? name.substring("models/".length()) : name;
                String display = node.path("displayName").asText(key);
                models.add(new RemoteModel(key, display, null, null));
            }
        } catch (AiProviderException error) {
            throw error;
        } catch (Exception parseError) {
            throw new AiProviderException(ErrorCode.AI_PROVIDER_BAD_RESPONSE, false, null, null);
        }
        return models;
    }
}
