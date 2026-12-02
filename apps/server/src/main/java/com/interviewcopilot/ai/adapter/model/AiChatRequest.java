package com.interviewcopilot.ai.adapter.model;

import java.util.List;

/**
 * 统一聊天请求（与供应商无关）。
 *
 * @param messages       对话消息（按时间顺序）
 * @param temperature    采样温度（0–2）
 * @param maxOutputTokens 最大输出 token（可为 {@code null}，由供应商默认）
 * @param stream         是否流式（V0.1 恒为 {@code true}，保留字段以便未来扩展）
 */
public record AiChatRequest(
        List<ChatMessage> messages,
        Double temperature,
        Integer maxOutputTokens,
        boolean stream) {

    public AiChatRequest {
        messages = messages == null ? List.of() : List.copyOf(messages);
    }

    /** 单条消息。 */
    public record ChatMessage(String role, String content) {

        public static final String SYSTEM = "system";
        public static final String USER = "user";
        public static final String ASSISTANT = "assistant";

        public ChatMessage {
            if (role == null || role.isBlank()) {
                throw new IllegalArgumentException("role 不能为空");
            }
            if (content == null) {
                content = "";
            }
        }

        public static ChatMessage system(String content) {
            return new ChatMessage(SYSTEM, content);
        }

        public static ChatMessage user(String content) {
            return new ChatMessage(USER, content);
        }

        public static ChatMessage assistant(String content) {
            return new ChatMessage(ASSISTANT, content);
        }
    }

    /** 便捷构造：单轮用户提问。 */
    public static AiChatRequest singleUser(String question, Double temperature, Integer maxOutputTokens) {
        return new AiChatRequest(List.of(ChatMessage.user(question)), temperature, maxOutputTokens, true);
    }
}
