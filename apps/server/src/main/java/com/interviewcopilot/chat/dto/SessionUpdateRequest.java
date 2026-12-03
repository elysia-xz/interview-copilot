package com.interviewcopilot.chat.dto;

import jakarta.validation.constraints.Size;

/**
 * 会话部分更新请求（API.md §5.6.4）。
 *
 * <p>字段为 {@code null} 表示"不修改"；{@code systemPrompt} 需要支持"显式清空"，
 * 因此用 {@link SystemPromptPatch} 区分"未传"与"传 null"。
 */
public record SessionUpdateRequest(
        @Size(max = 100, message = "title 长度不能超过 100") String title,
        Boolean pinned,
        Boolean archived,
        SystemPromptPatch systemPrompt) {

    /**
     * {@code systemPrompt} 的补丁包装：外层为 {@code null} 表示不改；
     * 内层 {@code value} 为 {@code null} 表示清空。
     */
    public record SystemPromptPatch(@Size(max = 8000, message = "systemPrompt 不能超过 8000 字符") String value) {
    }

    public boolean isEmpty() {
        return title == null && pinned == null && archived == null && systemPrompt == null;
    }
}
