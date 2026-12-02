package com.interviewcopilot.ai.adapter.openai;

import java.util.function.Consumer;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.interviewcopilot.ai.adapter.model.AiProviderException;
import com.interviewcopilot.ai.adapter.model.AiStreamEvent;
import com.interviewcopilot.common.error.ErrorCode;

/**
 * OpenAI 兼容协议的 SSE 行解析器（TASK-020）。
 *
 * <p>输入是上游返回的**逐行文本**（已按行拆分），输出是归一化的
 * {@link AiStreamEvent}。设计为可变对象 + 逐行喂入，便于单测覆盖各种怪行。
 *
 * <p>规则（AI-INTEGRATION.md）：
 * <ul>
 *   <li>忽略空行、注释行（以 {@code :} 开头，如心跳 {@code : keep-alive}）；</li>
 *   <li>{@code data: [DONE]} → 结束（{@code finishReason} 取已见值，缺省 {@code stop}）；</li>
 *   <li>{@code choices[0].delta.content} → {@code TextDelta}；</li>
 *   <li>{@code choices[0].delta.reasoning_content} → {@code ReasoningDelta}（与正文不混淆）；</li>
 *   <li>顶层 {@code usage} → {@code Usage(estimated=false)}；</li>
 *   <li>{@code choices[0].finish_reason} 非空 → 记录（最终决定 {@code Completed} 的取值）；</li>
 *   <li>无法解析的行**跳过**（容错），但带 {@code error} 对象的响应 → {@code AI_PROVIDER_BAD_RESPONSE}。</li>
 * </ul>
 */
public class OpenAiSseParser {

    private final ObjectMapper objectMapper;
    private String finishReason;
    private boolean usageEmitted;
    private boolean done;
    private boolean completedEmitted;

    public OpenAiSseParser(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    /** 是否已收到 {@code [DONE]} 或已发出 {@code Completed}。 */
    public boolean isDone() {
        return done || completedEmitted;
    }

    /** 当前记录的 finish_reason（可能为 {@code null}）。 */
    public String finishReason() {
        return finishReason;
    }

    /**
     * 喂入一行；产生的事件通过 {@code sink} 回调。
     */
    public void feed(String rawLine, Consumer<AiStreamEvent> sink) {
        if (rawLine == null || completedEmitted) {
            return;
        }
        String line = rawLine.trim();
        if (line.isEmpty() || line.startsWith(":")) {
            return;
        }
        if (!line.startsWith("data:")) {
            // 非 data 行（如 event: 或其它字段）忽略
            return;
        }

        String payload = line.substring("data:".length()).trim();
        if (payload.isEmpty()) {
            return;
        }
        if ("[DONE]".equals(payload)) {
            done = true;
            emitCompleted(sink);
            return;
        }

        JsonNode root;
        try {
            root = objectMapper.readTree(payload);
        } catch (Exception parseError) {
            // 单行解析失败不终止整条流（供应商可能插入非标准行）
            return;
        }
        if (root == null || root.isMissingNode()) {
            return;
        }

        if (root.hasNonNull("error")) {
            throw new AiProviderException(
                    ErrorCode.AI_PROVIDER_BAD_RESPONSE, false, null,
                    null);
        }

        if (root.hasNonNull("usage") && !usageEmitted) {
            JsonNode usage = root.get("usage");
            int prompt = usage.path("prompt_tokens").asInt(0);
            int completion = usage.path("completion_tokens").asInt(0);
            usageEmitted = true;
            sink.accept(new AiStreamEvent.Usage(prompt, completion, false));
        }

        JsonNode choices = root.path("choices");
        if (!choices.isArray() || choices.isEmpty()) {
            return;
        }
        JsonNode choice = choices.get(0);
        String reason = choice.path("finish_reason").isNull()
                ? null
                : choice.path("finish_reason").asText(null);
        if (reason != null && !reason.isBlank()) {
            finishReason = reason;
        }

        JsonNode delta = choice.path("delta");
        if (delta.isObject()) {
            String reasoning = delta.path("reasoning_content").asText(null);
            if (reasoning != null && !reasoning.isEmpty()) {
                sink.accept(new AiStreamEvent.ReasoningDelta(reasoning));
            }
            String content = delta.path("content").asText(null);
            if (content != null && !content.isEmpty()) {
                sink.accept(new AiStreamEvent.TextDelta(content));
            }
        }
    }

    /**
     * 上游流自然结束（未收到 {@code [DONE]}）时调用，补齐 {@code Completed}。
     */
    public void finish(Consumer<AiStreamEvent> sink) {
        emitCompleted(sink);
    }

    private void emitCompleted(Consumer<AiStreamEvent> sink) {
        if (completedEmitted) {
            return;
        }
        completedEmitted = true;
        String reason = finishReason == null || finishReason.isBlank()
                ? AiStreamEvent.Completed.STOP
                : finishReason;
        sink.accept(new AiStreamEvent.Completed(reason));
    }
}
