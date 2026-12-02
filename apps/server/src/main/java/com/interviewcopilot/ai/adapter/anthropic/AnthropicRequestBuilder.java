package com.interviewcopilot.ai.adapter.anthropic;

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
 * 组装 Anthropic Messages API 的请求体与请求头（TASK-021）。
 *
 * <p>与 OpenAI 的差异：
 * <ul>
 *   <li>system prompt 是**顶层字段**而不是 messages 里的一条；</li>
 *   <li>Anthropic 不支持 `reasoning_content`，思考内容用 `thinking` 块（此处仅透传消息）；</li>
 *   <li>鉴权头是 {@code x-api-key}，另需 {@code anthropic-version}；</li>
 *   <li>{@code max_tokens} **必填**（Anthropic 要求），缺省时用 4096。</li>
 * </ul>
 */
public class AnthropicRequestBuilder {

    /** Anthropic 要求 max_tokens 必填；未配置时的保守默认值。 */
    static final int DEFAULT_MAX_TOKENS = 4096;
    static final String ANTHROPIC_VERSION = "2023-06-01";

    private static final List<String> FORBIDDEN_HEADERS =
            List.of("authorization", "x-api-key", "api-key", "anthropic-version");

    private final ObjectMapper objectMapper;

    public AnthropicRequestBuilder(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    /** 组装 JSON 请求体：system 抽取到顶层，其余 user/assistant 进 messages。 */
    public String buildBody(ProviderRuntimeConfig cfg, AiChatRequest request) {
        ObjectNode root = objectMapper.createObjectNode();
        root.put("model", cfg.modelKey() == null ? "" : cfg.modelKey());
        root.put("stream", true);

        Integer maxTokens = request.maxOutputTokens() != null
                ? request.maxOutputTokens()
                : cfg.maxOutputTokens();
        root.put("max_tokens", maxTokens != null && maxTokens > 0 ? maxTokens : DEFAULT_MAX_TOKENS);

        Double temperature = request.temperature() != null ? request.temperature() : cfg.temperature();
        if (temperature != null) {
            root.put("temperature", temperature);
        }

        StringBuilder systemPrompt = new StringBuilder();
        ArrayNode messages = root.putArray("messages");
        for (AiChatRequest.ChatMessage message : request.messages()) {
            if (AiChatRequest.ChatMessage.SYSTEM.equals(message.role())) {
                if (systemPrompt.length() > 0) {
                    systemPrompt.append("\n\n");
                }
                systemPrompt.append(message.content());
                continue;
            }
            ObjectNode node = messages.addObject();
            node.put("role", message.role());
            node.put("content", message.content());
        }
        if (systemPrompt.length() > 0) {
            root.put("system", systemPrompt.toString());
        }
        return root.toString();
    }

    /** 请求头：x-api-key + anthropic-version；extraHeaders 不得覆盖鉴权相关头。 */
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
                        "供应商附加头不得包含鉴权头或 anthropic-version（请使用 apiKey 字段配置密钥）");
            }
            headers.put(name, entry.getValue() == null ? "" : entry.getValue());
        }

        // 鉴权相关头最后写入，保证不被覆盖
        headers.put("x-api-key", cfg.apiKey() == null ? "" : cfg.apiKey());
        headers.put("anthropic-version", ANTHROPIC_VERSION);
        return headers;
    }
}
