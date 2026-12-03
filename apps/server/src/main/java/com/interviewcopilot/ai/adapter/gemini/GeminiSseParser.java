package com.interviewcopilot.ai.adapter.gemini;

import java.util.function.Consumer;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.interviewcopilot.ai.adapter.model.AiProviderException;
import com.interviewcopilot.ai.adapter.model.AiStreamEvent;
import com.interviewcopilot.common.error.ErrorCode;

/**
 * Gemini {@code streamGenerateContent?alt=sse} 的分片解析器（TASK-022）。
 *
 * <p>关键差异（AI-INTEGRATION.md §7.4）：Gemini 的每个 {@code data:} 负载是一个**完整的**
 * {@code GenerateContentResponse}，而不是 OpenAI 那种 delta；文本需要取
 * {@code candidates[0].content.parts[].text} 逐块追加。
 *
 * <p>规则：
 * <ol>
 *   <li>{@code promptFeedback.blockReason} 且无 candidates → 提示词被安全策略拦截 → {@code AI_PROVIDER_BAD_RESPONSE}；</li>
 *   <li>{@code parts[].text} 非空 → {@code TextDelta}；</li>
 *   <li>{@code usageMetadata} 可能在多块出现 → **取最后一次**，结束时只上报一次 {@code Usage}；</li>
 *   <li>{@code finishReason}：{@code STOP}→stop、{@code MAX_TOKENS}→length；
 *       {@code SAFETY/RECITATION/LANGUAGE/OTHER}：无 delta 时抛 {@code AI_PROVIDER_BAD_RESPONSE}，
 *       已有 delta 时以 {@code Completed("stop")} 结束并记录（不静默当成成功，见 {@link #blocked()}）。</li>
 * </ol>
 */
public class GeminiSseParser {

    private final ObjectMapper objectMapper;
    private final Runnable onBlockedWarning;

    private int promptTokens;
    private int candidatesTokens;
    private boolean hasUsage;
    private boolean usageEmitted;
    private boolean producedText;
    private boolean completed;
    private boolean blocked;
    private String blockedReason;

    public GeminiSseParser(ObjectMapper objectMapper) {
        this(objectMapper, () -> { });
    }

    public GeminiSseParser(ObjectMapper objectMapper, Runnable onBlockedWarning) {
        this.objectMapper = objectMapper;
        this.onBlockedWarning = onBlockedWarning;
    }

    public boolean isDone() {
        return completed;
    }

    /** 内容是否被上游安全策略拦截（用于消息状态/日志体现）。 */
    public boolean blocked() {
        return blocked;
    }

    public String blockedReason() {
        return blockedReason;
    }

    /** 喂入一行原始 SSE 文本。 */
    public void feed(String rawLine, Consumer<AiStreamEvent> sink) {
        if (rawLine == null || completed) {
            return;
        }
        String line = rawLine.trim();
        if (line.isEmpty() || line.startsWith(":")) {
            return;
        }
        if (!line.startsWith("data:")) {
            return;
        }
        String payload = line.substring("data:".length()).trim();
        if (payload.isEmpty() || "[DONE]".equals(payload)) {
            return;
        }

        JsonNode root;
        try {
            root = objectMapper.readTree(payload);
        } catch (Exception parseError) {
            return; // 单块容错
        }

        JsonNode promptFeedback = root.path("promptFeedback");
        String promptBlock = promptFeedback.path("blockReason").asText(null);
        JsonNode candidates = root.path("candidates");
        boolean hasCandidates = candidates.isArray() && !candidates.isEmpty();

        if (promptBlock != null && !promptBlock.isBlank() && !hasCandidates) {
            // 提示词被拦截：不可重试，明确报错
            throw new AiProviderException(ErrorCode.AI_PROVIDER_BAD_RESPONSE, false, null, null);
        }

        if (root.hasNonNull("usageMetadata")) {
            JsonNode usage = root.get("usageMetadata");
            promptTokens = usage.path("promptTokenCount").asInt(promptTokens);
            candidatesTokens = usage.path("candidatesTokenCount").asInt(candidatesTokens);
            hasUsage = true;
        }

        if (!hasCandidates) {
            return;
        }

        JsonNode candidate = candidates.get(0);
        JsonNode parts = candidate.path("content").path("parts");
        if (parts.isArray()) {
            for (JsonNode part : parts) {
                String text = part.path("text").asText("");
                if (!text.isEmpty()) {
                    producedText = true;
                    sink.accept(new AiStreamEvent.TextDelta(text));
                }
            }
        }

        String finishReason = candidate.path("finishReason").asText(null);
        if (finishReason != null && !finishReason.isBlank()) {
            handleFinish(finishReason, sink);
        }
    }

    private void handleFinish(String finishReason, Consumer<AiStreamEvent> sink) {
        switch (finishReason) {
            case "STOP" -> finishWith("stop", sink);
            case "MAX_TOKENS" -> finishWith("length", sink);
            case "SAFETY", "RECITATION", "LANGUAGE", "OTHER", "BLOCKLIST", "PROHIBITED_CONTENT" -> {
                blocked = true;
                blockedReason = finishReason;
                if (!producedText) {
                    // 无任何内容即被拦截：按上游内容拦截报错，不可重试
                    throw new AiProviderException(
                            ErrorCode.AI_PROVIDER_BAD_RESPONSE, false, null, null);
                }
                // 已有部分内容：记录警告后按正常结束处理（不静默当作成功）
                onBlockedWarning.run();
                finishWith(AiStreamEvent.Completed.STOP, sink);
            }
            default -> finishWith(AiStreamEvent.Completed.STOP, sink);
        }
    }

    private void finishWith(String reason, Consumer<AiStreamEvent> sink) {
        if (completed) {
            return;
        }
        emitUsage(sink);
        completed = true;
        sink.accept(new AiStreamEvent.Completed(reason));
    }

    private void emitUsage(Consumer<AiStreamEvent> sink) {
        if (usageEmitted || !hasUsage) {
            return;
        }
        usageEmitted = true;
        sink.accept(new AiStreamEvent.Usage(promptTokens, candidatesTokens, false));
    }

    /**
     * 流自然结束（连接关闭）时调用。
     *
     * @throws AiProviderException 从未出现 {@code finishReason} 且已有内容 → 流中断
     */
    public void finishIfNeeded(Consumer<AiStreamEvent> sink) {
        if (completed) {
            return;
        }
        if (producedText) {
            throw new AiProviderException(ErrorCode.AI_STREAM_INTERRUPTED, false, null, null);
        }
        finishWith(AiStreamEvent.Completed.STOP, sink);
    }

    /** 供测试断言。 */
    public int promptTokens() {
        return promptTokens;
    }

    /** 供测试断言。 */
    public int candidatesTokens() {
        return candidatesTokens;
    }
}
