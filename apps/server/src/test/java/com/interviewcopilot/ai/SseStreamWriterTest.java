package com.interviewcopilot.ai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;

import org.junit.jupiter.api.Test;

import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * UT-SSE-001：SSE 格式化（事件名 / data JSON / UTF-8 / 心跳 / 结束语义）。
 */
class SseStreamWriterTest {

    private final ObjectMapper mapper = new ObjectMapper();

    private static String text(ByteArrayOutputStream out) {
        return out.toString(StandardCharsets.UTF_8);
    }

    @Test
    void writesEventWithNameAndJsonData() {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        SseStreamWriter writer = new SseStreamWriter(out, mapper);

        writer.event("delta", java.util.Map.of("content", "JVM"));

        assertThat(text(out)).isEqualTo("event: delta\ndata: {\"content\":\"JVM\"}\n\n");
    }

    @Test
    void writesUtf8ChineseUnescaped() {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        SseStreamWriter writer = new SseStreamWriter(out, mapper);

        writer.event("delta", java.util.Map.of("content", "内存模型"));

        // UTF-8 编码后按 UTF-8 解码应还原中文（不能依赖平台默认编码）
        assertThat(text(out)).contains("内存模型");
        assertThat(out.toByteArray()).isNotEmpty();
    }

    @Test
    void multipleEventsAreSeparatedByBlankLine() {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        SseStreamWriter writer = new SseStreamWriter(out, mapper);

        writer.event("start", java.util.Map.of("sessionId", 1));
        writer.event("done", java.util.Map.of("finishReason", "stop"));

        String body = text(out);
        assertThat(body.split("\n\n")).hasSize(2);
        assertThat(body).startsWith("event: start\n");
        assertThat(body).contains("event: done\n");
    }

    @Test
    void pingIsCommentLineWithoutData() {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        SseStreamWriter writer = new SseStreamWriter(out, mapper);

        writer.ping();

        assertThat(text(out)).isEqualTo(": ping\n\n");
        assertThat(text(out)).doesNotContain("data:");
    }

    @Test
    void closeIsIdempotentAndStopsWrites() {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        SseStreamWriter writer = new SseStreamWriter(out, mapper);

        writer.event("start", java.util.Map.of());
        int lengthAfterStart = text(out).length();
        writer.close();
        writer.close(); // 幂等

        writer.event("done", java.util.Map.of());
        assertThat(text(out).length()).as("close 后不应再写入").isEqualTo(lengthAfterStart);
        assertThat(writer.isClosed()).isTrue();
    }

    @Test
    void writeFailureSurfacesAsClientDisconnected() {
        // 模拟客户端断开：输出流一旦写入就抛异常
        ByteArrayOutputStream failing = new ByteArrayOutputStream() {
            @Override
            public synchronized void write(byte[] b, int off, int len) {
                throw new IllegalStateException("broken pipe");
            }
        };
        SseStreamWriter writer = new SseStreamWriter(failing, mapper);

        assertThatThrownBy(() -> writer.event("delta", java.util.Map.of("content", "x")))
                .isInstanceOf(SseStreamWriter.ClientDisconnectedException.class);
    }

    @Test
    void unserializablePayloadFallsBackToEmptyObject() {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        SseStreamWriter writer = new SseStreamWriter(out, mapper);

        // 匿名对象带自引用会导致序列化失败；不应抛给调用方
        writer.event("delta", new Object() {
            @SuppressWarnings("unused")
            public Object getSelf() {
                return this;
            }
        });

        assertThat(text(out)).startsWith("event: delta\ndata: ");
    }
}
