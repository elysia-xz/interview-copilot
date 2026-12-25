package com.interviewcopilot.chat;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

/**
 * UT-SSE-002（部分）：请求校验与自动标题规则。
 *
 * <p>端到端错误映射见 {@code ChatCompletionEndpointTest}。
 */
class ChatRequestRulesTest {

    @Test
    void autoTitleTruncatesToThirtyChars() {
        String question = "请解释 JVM 内存模型，并说明 volatile 的作用以及 happens-before 的关系";
        String title = ChatService.autoTitle(question);

        assertThat(title).hasSize(30);
        assertThat(question).startsWith(title);
    }

    @Test
    void autoTitleKeepsShortQuestionWhole() {
        assertThat(ChatService.autoTitle("什么是 volatile")).isEqualTo("什么是 volatile");
    }

    @Test
    void autoTitleCollapsesWhitespace() {
        assertThat(ChatService.autoTitle("  JVM  内存\n模型  ")).isEqualTo("JVM 内存 模型");
    }

    @Test
    void autoTitleHandlesBlank() {
        assertThat(ChatService.autoTitle(null)).isEqualTo("新会话");
        assertThat(ChatService.autoTitle("   ")).isEqualTo("新会话");
    }

    @Test
    void streamDefaultsToTrue() {
        var request = new com.interviewcopilot.chat.dto.ChatCompletionRequest(
                "req", null, "q", 1L, "m", null, null, null, null, null, null, null, null, null);
        assertThat(request.streamOrDefault()).isTrue();

        var nonStream = new com.interviewcopilot.chat.dto.ChatCompletionRequest(
                "req", null, "q", 1L, "m", null, null, null, null, null, false, null, null, null);
        assertThat(nonStream.streamOrDefault()).isFalse();
    }
}
