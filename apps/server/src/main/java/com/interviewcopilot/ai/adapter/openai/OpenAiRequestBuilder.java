package com.interviewcopilot.ai.adapter.openai;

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
 * 组装 OpenAI 兼容的 {@code /chat/completions} 请求体与请求头（TASK-020）。
 *
 * <p>要点：
 * <ul>
 *   <li>{@code stream: true} 且尝试 {@code stream_options.include_usage=true}（供应商不支持时可忽略）；</li>
 *   <li>{@code max_tokens} 仅在配置了上限时出现；</li>
 *   <li>{@code extra_headers} 合并到请求头，但**禁止覆盖鉴权头**（Authorization）；
 *       若配置里夹带鉴权头，直接拒绝（400），避免用户把 Key 写进 DB。</li>
 * </ul>
 */
public class OpenAiRequestBuilder {

    private static final List<String> FORBIDDEN_HEADERS =
            List.of("authorization", "x-api-key", "api-key");

    private final ObjectMapper objectMapper;

    public OpenAiRequestBuilder(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    /** 组装 JSON 请求体（字符串）。 */
    public String buildBody(ProviderRuntimeConfig cfg, AiChatRequest request) {
        ObjectNode root = objectMapper.createObjectNode();
        root.put("model", cfg.modelKey() == null ? "" : cfg.modelKey());
        root.put("stream", true);

        ObjectNode streamOptions = root.putObject("stream_options");
        streamOptions.put("include_usage", true);

        Double temperature = request.temperature() != null ? request.temperature() : cfg.temperature();
        if (temperature != null) {
            root.put("temperature", temperature);
        }
        Integer maxTokens = request.maxOutputTokens() != null
                ? request.maxOutputTokens()
                : cfg.maxOutputTokens();
        if (maxTokens != null && maxTokens > 0) {
            root.put("max_tokens", maxTokens);
        }

        ArrayNode messages = root.putArray("messages");
        for (AiChatRequest.ChatMessage message : request.messages()) {
            ObjectNode node = messages.addObject();
            node.put("role", message.role());
            node.put("content", message.content());
        }
        return root.toString();
    }

    /** 合并后的请求头（含鉴权头）。 */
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
                // 安全：禁止通过附加头注入鉴权信息（Key 只允许来自 CredMan）
                throw new BusinessException(
                        ErrorCode.COMMON_VALIDATION_FAILED,
                        "供应商附加头不得包含鉴权头（请使用 apiKey 字段配置密钥）");
            }
            headers.put(name, entry.getValue() == null ? "" : entry.getValue());
        }

        // 鉴权头最后写入，保证不被附加头覆盖
        headers.put("Authorization", "Bearer " + (cfg.apiKey() == null ? "" : cfg.apiKey()));
        return headers;
    }
}
