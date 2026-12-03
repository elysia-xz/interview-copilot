package com.interviewcopilot.chat.dto;

import jakarta.validation.constraints.Size;

/**
 * 新建会话请求（API.md §5.6.1，全部可选）。
 *
 * <p>省略 {@code title} 时用"新会话"；省略 {@code promptCode} 时用 {@code QA_DEFAULT}；
 * {@code providerId}/{@code modelKey} 省略时回退设置项（本任务先支持显式传入 + 默认值）。
 */
public record SessionCreateRequest(
        @Size(max = 100, message = "title 长度不能超过 100") String title,
        String scene,
        Long providerId,
        String modelKey,
        String promptCode) {
}
