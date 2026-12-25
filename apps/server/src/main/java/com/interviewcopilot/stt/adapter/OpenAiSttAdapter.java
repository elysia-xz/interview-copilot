package com.interviewcopilot.stt.adapter;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.interviewcopilot.common.error.BusinessException;
import com.interviewcopilot.common.error.ErrorCode;

/**
 * OpenAI 兼容 STT 适配器（TASK-085 / ADR-025）。
 *
 * <p>{@code POST {baseUrl}/audio/transcriptions}，multipart/form-data：
 * model=whisper-1、response_format=json、可选 language、file=音频。单次请求超时默认 30 s。
 *
 * <p>**隐私**：音频只存在内存 byte[]，不写临时文件；日志只记录状态/耗时，
 * 不记录音频、不记录转写文本、不记录 API Key；错误信息不回显供应商响应体。
 */
@Component
public class OpenAiSttAdapter implements SttProtocolAdapter {

    public static final String DEFAULT_MODEL = "whisper-1";
    private static final String BOUNDARY_PREFIX = "----ICPAudioBoundary";

    private final ObjectMapper objectMapper;
    private final HttpClient client;
    private final long timeoutMs;

    public OpenAiSttAdapter(
            ObjectMapper objectMapper,
            @Value("${app.stt.timeout-ms:30000}") long timeoutMs) {
        this.objectMapper = objectMapper;
        this.timeoutMs = timeoutMs;
        this.client = HttpClient.newBuilder()
                .connectTimeout(Duration.ofMillis(Math.min(timeoutMs, 5000)))
                .build();
    }

    @Override
    public SttProtocol protocol() {
        return SttProtocol.OPENAI_STT;
    }

    @Override
    public SttResult transcribe(SttRuntimeConfig config, SttAudio audio) {
        URI uri;
        try {
            uri = URI.create(config.baseUrl() + "/audio/transcriptions");
        } catch (RuntimeException error) {
            throw new BusinessException(ErrorCode.COMMON_VALIDATION_FAILED, "STT 供应商 Base URL 不合法");
        }
        String boundary = BOUNDARY_PREFIX + UUID.randomUUID().toString().replace("-", "");
        byte[] body = buildMultipart(boundary, config.language(), audio);
        try {
            HttpRequest request = HttpRequest.newBuilder(uri)
                    .timeout(Duration.ofMillis(timeoutMs))
                    .header("Authorization", "Bearer " + config.apiKey())
                    .header("Content-Type", "multipart/form-data; boundary=" + boundary)
                    .header("Accept", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofByteArray(body))
                    .build();
            HttpResponse<String> response = client.send(
                    request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            int status = response.statusCode();
            if (status == 401 || status == 403) {
                throw new BusinessException(ErrorCode.AI_PROVIDER_AUTH_FAILED,
                        "STT 供应商鉴权失败（API Key 无效或无权限）");
            }
            if (status == 429) {
                throw new BusinessException(ErrorCode.AI_PROVIDER_RATE_LIMITED,
                        "STT 供应商限流或配额不足，请稍后重试或改用文字输入");
            }
            if (status < 200 || status >= 300) {
                throw new BusinessException(ErrorCode.AI_PROVIDER_BAD_RESPONSE,
                        "STT 供应商转写失败（HTTP " + status + "），可改用文字输入");
            }
            return parseResult(response.body(), response.headers().firstValue("x-request-id").orElse(null));
        } catch (HttpTimeoutException timeout) {
            throw new BusinessException(ErrorCode.AI_PROVIDER_TIMEOUT,
                    "STT 转写超时（超过 " + timeoutMs + " ms），可改用文字输入");
        } catch (IOException error) {
            throw new BusinessException(ErrorCode.AI_PROVIDER_CONNECT_FAILED,
                    "无法连接 STT 供应商，请检查网络与 Base URL，或改用文字输入");
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new BusinessException(ErrorCode.AI_PROVIDER_CONNECT_FAILED,
                    "STT 转写被中断，可改用文字输入");
        }
    }

    private SttResult parseResult(String responseBody, String providerRequestId) {
        try {
            JsonNode root = objectMapper.readTree(responseBody == null ? "" : responseBody);
            if (root == null || !root.isObject()) {
                throw invalidResponse();
            }
            JsonNode textNode = root.get("text");
            if (textNode == null || !textNode.isTextual()) {
                throw invalidResponse();
            }
            String language = null;
            JsonNode languageNode = root.get("language");
            if (languageNode != null && languageNode.isTextual()) {
                language = languageNode.asText();
            }
            Long durationMs = null;
            JsonNode durationNode = root.get("duration");
            if (durationNode != null && durationNode.isNumber()) {
                durationMs = Math.max(0L, Math.round(durationNode.asDouble() * 1000.0));
            }
            return new SttResult(textNode.asText(), language, durationMs, providerRequestId);
        } catch (BusinessException error) {
            throw error;
        } catch (Exception error) {
            throw invalidResponse();
        }
    }

    private static BusinessException invalidResponse() {
        return new BusinessException(ErrorCode.AI_PROVIDER_BAD_RESPONSE,
                "STT 供应商返回了无法识别的响应，可改用文字输入");
    }

    /** 构造 multipart 请求体（内存）。公开为包内可见便于单测断言格式。 */
    byte[] buildMultipart(String boundary, String language, SttAudio audio) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        writeField(out, boundary, "model", DEFAULT_MODEL);
        writeField(out, boundary, "response_format", "json");
        if (language != null && !language.isBlank()) {
            writeField(out, boundary, "language", language);
        }
        String filename = audio.filename() == null || audio.filename().isBlank()
                ? "audio.webm"
                : audio.filename().replaceAll("[\"\\r\\n]", "_");
        String mime = audio.mimeType() == null || audio.mimeType().isBlank()
                ? "application/octet-stream"
                : audio.mimeType();
        write(out, "--" + boundary + "\r\n");
        write(out, "Content-Disposition: form-data; name=\"file\"; filename=\"" + filename + "\"\r\n");
        write(out, "Content-Type: " + mime + "\r\n\r\n");
        out.writeBytes(audio.data() == null ? new byte[0] : audio.data());
        write(out, "\r\n--" + boundary + "--\r\n");
        return out.toByteArray();
    }

    private static void writeField(ByteArrayOutputStream out, String boundary, String name, String value) {
        write(out, "--" + boundary + "\r\n");
        write(out, "Content-Disposition: form-data; name=\"" + name + "\"\r\n\r\n");
        write(out, value + "\r\n");
    }

    private static void write(ByteArrayOutputStream out, String text) {
        out.writeBytes(text.getBytes(StandardCharsets.UTF_8));
    }
}
