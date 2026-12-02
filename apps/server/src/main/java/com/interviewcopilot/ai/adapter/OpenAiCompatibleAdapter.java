package com.interviewcopilot.ai.adapter;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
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
import com.interviewcopilot.ai.adapter.model.AiChatRequest;
import com.interviewcopilot.ai.adapter.model.AiProviderException;
import com.interviewcopilot.ai.adapter.model.AiStreamEvent;
import com.interviewcopilot.ai.adapter.model.CancellationToken;
import com.interviewcopilot.ai.adapter.model.ProbeResult;
import com.interviewcopilot.ai.adapter.model.ProviderRuntimeConfig;
import com.interviewcopilot.ai.adapter.model.RemoteModel;
import com.interviewcopilot.ai.adapter.openai.OpenAiErrorMapper;
import com.interviewcopilot.ai.adapter.openai.OpenAiRequestBuilder;
import com.interviewcopilot.ai.adapter.openai.OpenAiSseParser;
import com.interviewcopilot.common.error.ErrorCode;

/**
 * OpenAI 兼容协议适配器（TASK-020）：覆盖 OpenAI、DeepSeek 与自定义兼容端点。
 *
 * <p>实现要点：
 * <ul>
 *   <li>仅使用 JDK 21 {@link HttpClient}（ADR-008），不引入第三方 HTTP 客户端；</li>
 *   <li>流式：{@code BodyHandlers.ofLines()} + 逐行喂给 {@link OpenAiSseParser}；</li>
 *   <li>超时：首包用 {@code sendAsync + get(firstByteTimeout)} 约束；
 *       空闲/整体由看门狗线程监控（超时即关闭响应流）；</li>
 *   <li>取消：注册 {@link CancellationToken#onCancel} 关闭响应流，读取循环检测到后立即退出；</li>
 *   <li>错误：统一经 {@link OpenAiErrorMapper} 归一化，异常不含上游报文。</li>
 * </ul>
 */
@Component
public class OpenAiCompatibleAdapter implements AiProtocolAdapter {

    private static final Logger log = LoggerFactory.getLogger(OpenAiCompatibleAdapter.class);
    private static final String CHAT_PATH = "/chat/completions";
    private static final String MODELS_PATH = "/models";

    private final HttpClient httpClient;
    private final ObjectMapper objectMapper;
    private final OpenAiRequestBuilder requestBuilder;
    private final TimeoutPolicy timeoutPolicy;

    public OpenAiCompatibleAdapter(ObjectMapper objectMapper, TimeoutPolicy timeoutPolicy) {
        this.objectMapper = objectMapper;
        this.timeoutPolicy = timeoutPolicy;
        this.requestBuilder = new OpenAiRequestBuilder(objectMapper);
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofMillis(timeoutPolicy.connectTimeoutMs()))
                .followRedirects(HttpClient.Redirect.NORMAL)
                .build();
    }

    @Override
    public ProviderProtocol protocol() {
        return ProviderProtocol.OPENAI_COMPATIBLE;
    }

    @Override
    public void streamChat(
            ProviderRuntimeConfig cfg,
            AiChatRequest request,
            Consumer<AiStreamEvent> sink,
            CancellationToken ct) {

        URI uri = resolve(cfg.baseUrl(), CHAT_PATH);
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

        // 取消：关闭响应流（适配器读取循环据此退出）
        ct.onCancel(() -> {
            aborted.set(true);
            Stream<String> stream = bodyStream.get();
            if (stream != null) {
                try {
                    stream.close();
                } catch (RuntimeException ignored) {
                    // 关闭失败不影响取消语义
                }
            }
        });

        HttpResponse<Stream<String>> response;
        try {
            CompletableFuture<HttpResponse<Stream<String>>> future =
                    httpClient.sendAsync(builder.build(), HttpResponse.BodyHandlers.ofLines());
            // 首包超时：等待响应头
            response = future.get(timeoutPolicy.firstByteTimeoutMs(), TimeUnit.MILLISECONDS);
        } catch (java.util.concurrent.TimeoutException timeout) {
            throw new AiProviderException(ErrorCode.AI_PROVIDER_TIMEOUT, true, null, null);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new AiProviderException(ErrorCode.AI_PROVIDER_TIMEOUT, true, null, null);
        } catch (Exception error) {
            throw OpenAiErrorMapper.fromNetworkError(error.getClass().getSimpleName());
        }

        Stream<String> lines = response.body();
        bodyStream.set(lines);

        if (response.statusCode() != 200) {
            String snippet = readSnippet(lines);
            Long retryAfter = parseRetryAfter(response.headers().firstValue("Retry-After").orElse(null));
            throw OpenAiErrorMapper.fromStatus(response.statusCode(), snippet, retryAfter);
        }

        OpenAiSseParser parser = new OpenAiSseParser(objectMapper);
        Thread watchdog = startWatchdog(aborted, abortReason, lastActivity, startedAt, bodyStream);

        try {
            java.util.Iterator<String> iterator = lines.iterator();
            while (true) {
                if (aborted.get()) {
                    if (abortReason.get() != null) {
                        throw abortReason.get();
                    }
                    return; // 用户取消
                }
                boolean hasNext;
                try {
                    hasNext = iterator.hasNext();
                } catch (RuntimeException streamError) {
                    if (aborted.get() && abortReason.get() != null) {
                        throw abortReason.get();
                    }
                    // 用户取消会关闭响应流，导致迭代器抛异常：这是**正常结束**，不是流中断
                    if (ct.isCancelled()) {
                        return;
                    }
                    throw new AiProviderException(
                            ErrorCode.AI_STREAM_INTERRUPTED, false, null, null);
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
                    return;
                }
            }
            parser.finish(sink);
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
            try {
                lines.close();
            } catch (RuntimeException ignored) {
                // 忽略关闭异常
            }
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
                long idle = now - lastActivity.get();
                long total = now - startedAt;
                AiProviderException failure = null;
                if (total > timeoutPolicy.totalTimeoutMs()) {
                    failure = new AiProviderException(ErrorCode.AI_PROVIDER_TIMEOUT, true, null, null);
                } else if (idle > timeoutPolicy.idleTimeoutMs()) {
                    failure = new AiProviderException(ErrorCode.AI_PROVIDER_TIMEOUT, true, null, null);
                }
                if (failure != null) {
                    abortReason.set(failure);
                    aborted.set(true);
                    Stream<String> stream = bodyStream.get();
                    if (stream != null) {
                        try {
                            stream.close();
                        } catch (RuntimeException ignored) {
                            // 忽略
                        }
                    }
                    return;
                }
            }
        }, "icp-openai-watchdog");
        thread.setDaemon(true);
        thread.start();
        return thread;
    }

    private String readSnippet(Stream<String> lines) {
        StringBuilder snippet = new StringBuilder();
        try (lines) {
            java.util.Iterator<String> iterator = lines.iterator();
            while (iterator.hasNext() && snippet.length() < 2000) {
                snippet.append(iterator.next());
            }
        } catch (RuntimeException ignored) {
            // 读不到报文时按无报文处理
        }
        return snippet.toString();
    }

    private static Long parseRetryAfter(String headerValue) {
        if (headerValue == null || headerValue.isBlank()) {
            return null;
        }
        try {
            // 仅支持秒数形式（HTTP-date 形式在此场景极少）
            double seconds = Double.parseDouble(headerValue.trim());
            return (long) Math.max(0, seconds * 1000);
        } catch (NumberFormatException ignored) {
            return null;
        }
    }

    @Override
    public ProbeResult testConnection(ProviderRuntimeConfig cfg) {
        long startedAt = System.currentTimeMillis();
        // 优先走模型列表（不产生对话费用）
        try {
            List<RemoteModel> models = listModels(cfg);
            return ProbeResult.ok(System.currentTimeMillis() - startedAt,
                    models.stream().map(RemoteModel::modelKey).toList());
        } catch (AiProviderException error) {
            // 鉴权/限流类错误直接上报，不再降级（避免多打一次上游）
            if (error.errorCode() == ErrorCode.AI_PROVIDER_AUTH_FAILED
                    || error.errorCode() == ErrorCode.AI_PROVIDER_RATE_LIMITED) {
                throw error;
            }
            log.debug("model list probe failed, falling back to minimal completion: {}", error.summary());
        }

        // 降级：最小对话请求（1 token 输出）
        AiChatRequest probe = new AiChatRequest(
                List.of(AiChatRequest.ChatMessage.user("ping")), 0.0, 1, true);
        CancellationToken token = new CancellationToken("probe");
        try {
            streamChat(cfg, probe, event -> { }, token);
            return ProbeResult.ok(System.currentTimeMillis() - startedAt);
        } catch (AiProviderException error) {
            throw error;
        }
    }

    @Override
    public List<RemoteModel> listModels(ProviderRuntimeConfig cfg) {
        URI uri = resolve(cfg.baseUrl(), MODELS_PATH);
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
            throw OpenAiErrorMapper.fromNetworkError(error.getClass().getSimpleName());
        }

        if (response.statusCode() != 200) {
            throw OpenAiErrorMapper.fromStatus(response.statusCode(), response.body(), null);
        }

        List<RemoteModel> models = new ArrayList<>();
        try {
            JsonNode root = objectMapper.readTree(response.body());
            JsonNode data = root.path("data");
            if (!data.isArray()) {
                throw new AiProviderException(ErrorCode.AI_PROVIDER_BAD_RESPONSE, false, null, null);
            }
            for (JsonNode node : data) {
                String id = node.path("id").asText(null);
                if (id != null && !id.isBlank()) {
                    String display = node.path("name").asText(id);
                    models.add(new RemoteModel(id, display, null, null));
                }
            }
        } catch (AiProviderException error) {
            throw error;
        } catch (Exception parseError) {
            throw new AiProviderException(ErrorCode.AI_PROVIDER_BAD_RESPONSE, false, null, null);
        }
        return models;
    }

    /** 拼接 baseUrl 与路径（baseUrl 已保证无尾部斜杠）。 */
    private static URI resolve(String baseUrl, String path) {
        String base = baseUrl == null ? "" : baseUrl.trim();
        if (base.endsWith("/")) {
            base = base.substring(0, base.length() - 1);
        }
        return URI.create(base + path);
    }

    /** 供测试断言：当前生效的超时策略。 */
    TimeoutPolicy timeoutPolicy() {
        return timeoutPolicy;
    }

    private static Optional<String> firstHeader(HttpResponse<?> response, String name) {
        return response.headers().firstValue(name);
    }
}
