package com.interviewcopilot.chat.dto;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * 流式问答请求（API.md §5.8 / 基线 §7.2）。
 *
 * <p>{@code requestId} 全局唯一，用于取消与幂等；重复提交返回 409。
 */
public record ChatCompletionRequest(
        @NotBlank(message = "requestId 不能为空")
        @Size(max = 64, message = "requestId 过长")
        String requestId,

        Long sessionId,

        @NotBlank(message = "question 不能为空")
        @Size(max = 20000, message = "question 不能超过 20000 字符")
        String question,

        @NotNull(message = "providerId 不能为空")
        Long providerId,

        @NotBlank(message = "modelKey 不能为空")
        String modelKey,

        String scene,
        String promptCode,
        @Size(max = 8000, message = "systemPrompt 不能超过 8000 字符")
        String systemPrompt,

        @DecimalMin(value = "0.0", message = "temperature 不能小于 0")
        @DecimalMax(value = "2.0", message = "temperature 不能大于 2")
        Double temperature,

        @Min(value = 1, message = "maxOutputTokens 至少为 1")
        @Max(value = 32768, message = "maxOutputTokens 不能超过 32768")
        Integer maxOutputTokens,

        Boolean stream,

        // ---- V0.2 TASK-080：可选证据化问答字段（全部省略时行为与 V0.1 完全一致）----
        @Min(value = 1, message = "resumeId 须为正整数")
        Long resumeId,

        @Min(value = 1, message = "jobId 须为正整数")
        Long jobId,

        @Size(max = 20, message = "answerMode 过长")
        String answerMode) {

    /** {@code stream} 缺省为 {@code true}（API.md 默认值）。 */
    public boolean streamOrDefault() {
        return stream == null || stream;
    }
}
