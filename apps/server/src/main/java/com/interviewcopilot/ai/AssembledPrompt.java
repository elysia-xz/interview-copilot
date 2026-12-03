package com.interviewcopilot.ai;

import java.util.ArrayList;
import java.util.List;

/**
 * 上下文装配结果（TASK-024）。
 *
 * <p>供 TASK-027 组装 SSE 请求与用量记录使用。
 *
 * @param systemPrompt    最终系统提示词（模板渲染 + 变量替换后的结果）
 * @param messages        历史消息（已过滤、按 seq 升序、已按预算截断），不含当前问题
 * @param question        当前用户问题（单独返回，便于调用方追加为最后一条 user 消息）
 * @param estimatedTokens 全部文本的估算 token 数（{@code ceil(chars/4)}，标记为估算）
 * @param truncated       是否发生过截断
 * @param droppedMessages 被丢弃的历史消息条数
 * @param templateCode    实际使用的模板 code（无模板时为 {@code null}）
 */
public record AssembledPrompt(
        String systemPrompt,
        List<ChatTurn> messages,
        String question,
        int estimatedTokens,
        boolean truncated,
        int droppedMessages,
        String templateCode) {

    /** 历史消息的简化视图（与表 {@code chat_message} 的 role/content 对应）。 */
    public record ChatTurn(String role, String content) {
    }

    public AssembledPrompt {
        messages = messages == null ? List.of() : List.copyOf(messages);
    }

    /** 全部文本字符数（用于测试断言预算）。 */
    public int totalChars() {
        int chars = systemPrompt == null ? 0 : systemPrompt.length();
        chars += question == null ? 0 : question.length();
        for (ChatTurn turn : messages) {
            chars += turn.content() == null ? 0 : turn.content().length();
        }
        return chars;
    }

    /** 便捷方法：把历史消息 + 当前问题拼成完整调用序列。 */
    public List<ChatTurn> withQuestion() {
        List<ChatTurn> all = new ArrayList<>(messages.size() + 1);
        all.addAll(messages);
        all.add(new ChatTurn("user", question));
        return all;
    }
}
