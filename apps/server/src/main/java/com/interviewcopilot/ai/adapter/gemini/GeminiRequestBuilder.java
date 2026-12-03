package com.interviewcopilot.ai.adapter.gemini;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.interviewcopilot.ai.adapter.model.AiChatRequest;
import com.interviewcopilot.ai.adapter.model.ProviderRuntimeConfig;
import com.interviewcopilot.common.error.BusinessException;
import com.interviewcopilot.common.error.ErrorCode;

/**
 * 组装 Gemini {@code streamGenerateContent} 的 URL、请求头与请求体（TASK-022）。
 *
 * <p>要点（AI-INTEGRATION.md §7.1–§7.2）：
 * <ul>
 *   <li>URL：{@code {baseUrl}/models/{model}:streamGenerateContent?alt=sse}；</li>
 *   <li>{@code modelKey} 若带 {@code models/} 前缀必须先剥离，否则路径会变成 {@code /models/models/...}；</li>
 *   <li>鉴权：{@code x-goog-api-key} 头，**禁止**把 Key 拼进 URL；</li>
 *   <li>body：{@code systemInstruction} + {@code contents}（assistant→model）+ {@code generationConfig}；</li>
 *   <li>无 {@code stream} 字段，流式由 URL 决定。</li>
 * </ul>
 */
public class GeminiRequestBuilder {

    static final String API_KEY_HEADER = "x-goog-api-key";

    private static final List<String> FORBIDDEN_HEADERS =
            List.of("authorization", "x-api-key", "api-key", "x-goog-api-key");

    private final ObjectMapper objectMapper;

    public GeminiRequestBuilder(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    /** 剥离 {@code models/} 前缀并做 URL 编码。 */
    public static String normalizeModelForPath(String modelKey) {
        String model = modelKey == null ? "" : modelKey.trim();
        if (model.startsWith("models/")) {
            model = model.substring("models/".length());
        }
        return URLEncoder.encode(model, StandardCharsets.UTF_8).replace("+", "%20");
    }

    /** 构造流式端点 URL。 */
    public static String streamUrl(String baseUrl, String modelKey) {
        String base = baseUrl == null ? "" : baseUrl.trim();
        if (base.endsWith("/")) {
            base = base.substring(0, base.length() - 1);
        }
        return base + "/models/" + normalizeModelForPath(modelKey) + ":streamGenerateContent?alt=sse";
    }

    /** 构造模型列表 URL。 */
    public static String modelsUrl(String baseUrl) {
        String base = baseUrl == null ? "" : baseUrl.trim();
        if (base.endsWith("/")) {
            base = base.substring(0, base.length() - 1);
        }
        return base + "/models";
    }

    /** 请求体：systemInstruction + contents + generationConfig。 */
    public String buildBody(ProviderRuntimeConfig cfg, AiChatRequest request) {
        ObjectNode root = objectMapper.createObjectNode();

        StringBuilder system = new StringBuilder();
        ArrayNode contents = root.putArray("contents");
        String lastRole = null;
        ArrayNode currentParts = null;

        for (AiChatRequest.ChatMessage message : request.messages()) {
            if (AiChatRequest.ChatMessage.SYSTEM.equals(message.role())) {
                if (system.length() > 0) {
                    system.append("\n\n");
                }
                system.append(message.content());
                continue;
            }
            String role = AiChatRequest.ChatMessage.ASSISTANT.equals(message.role()) ? "model" : "user";
            if (currentParts == null || !role.equals(lastRole)) {
                ObjectNode content = contents.addObject();
                content.put("role", role);
                currentParts = content.putArray("parts");
                lastRole = role;
            }
            currentParts.addObject().put("text", message.content());
        }

        if (system.length() > 0) {
            ObjectNode systemInstruction = root.putObject("systemInstruction");
            systemInstruction.putArray("parts").addObject().put("text", system.toString());
        }

        Double temperature = request.temperature() != null ? request.temperature() : cfg.temperature();
        Integer maxOutputTokens = request.maxOutputTokens() != null
                ? request.maxOutputTokens()
                : cfg.maxOutputTokens();
        if (temperature != null || maxOutputTokens != null) {
            ObjectNode generationConfig = root.putObject("generationConfig");
            if (temperature != null) {
                generationConfig.put("temperature", temperature);
            }
            if (maxOutputTokens != null && maxOutputTokens > 0) {
                generationConfig.put("maxOutputTokens", maxOutputTokens);
            }
        }
        return root.toString();
    }

    /** 请求头：Content-Type + x-goog-api-key；extraHeaders 不得覆盖鉴权头。 */
    public Map<String, String> buildHeaders(ProviderRuntimeConfig cfg) {
        Map<String, String> headers = new LinkedHashMap<>();
        headers.put("Content-Type", "application/json;charset=UTF-8");
        headers.put("Accept", "text/event-stream");

        for (Map.Entry<String, String> entry : cfg.extraHeaders().entrySet()) {
            String name = entry.getKey();
            if (name == null || name.isBlank()) {
                continue;
            }
            if (FORBIDDEN_HEADERS.contains(name.toLowerCase())) {
                throw new BusinessException(
                        ErrorCode.COMMON_VALIDATION_FAILED,
                        "供应商附加头不得包含鉴权头（请使用 apiKey 字段配置密钥）");
            }
            headers.put(name, entry.getValue() == null ? "" : entry.getValue());
        }

        headers.put(API_KEY_HEADER, cfg.apiKey() == null ? "" : cfg.apiKey());
        return headers;
    }
}
