package com.interviewcopilot.ai;

import java.io.OutputStream;
import java.io.PrintWriter;
import java.nio.charset.StandardCharsets;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * SSE 事件写出器（TASK-027，基线 §7.3 / API.md §6）。
 *
 * <p>只负责"把事件按 SSE 格式写到输出流"，不关心业务：
 * <ul>
 *   <li>{@code event: <name>} + {@code data: <json>} + 空行；</li>
 *   <li>心跳为注释行 {@code : ping}（不含 data，客户端应忽略）；</li>
 *   <li>每次写出后立刻 {@code flush()}，否则事件会攒在缓冲里"一次性到达"；</li>
 *   <li>写出失败（客户端断开）抛 {@link ClientDisconnectedException}，由编排层据此取消上游。</li>
 * </ul>
 */
public class SseStreamWriter {

    private static final Logger log = LoggerFactory.getLogger(SseStreamWriter.class);

    /** 客户端断开（写失败）时抛出，供编排层捕获并取消上游。 */
    public static class ClientDisconnectedException extends RuntimeException {
        public ClientDisconnectedException(String message, Throwable cause) {
            super(message, cause);
        }
    }

    private final PrintWriter writer;
    private final ObjectMapper objectMapper;
    private volatile boolean closed;

    public SseStreamWriter(OutputStream outputStream, ObjectMapper objectMapper) {
        // 显式 UTF-8：中文内容不能依赖平台默认编码，否则在非 UTF-8 机器上会乱码
        this.writer = new PrintWriter(new java.io.OutputStreamWriter(outputStream, StandardCharsets.UTF_8), false);
        this.objectMapper = objectMapper;
    }

    /** 发送一个命名事件（data 为对象，序列化为 JSON）。 */
    public void event(String name, Object data) {
        if (closed) {
            return;
        }
        String json;
        try {
            json = objectMapper.writeValueAsString(data);
        } catch (Exception serializationError) {
            // 序列化失败不能让流"假装成功"：用最小可读错误事件代替
            log.warn("sse payload serialization failed: {}", serializationError.getClass().getSimpleName());
            json = "{}";
        }
        try {
            writer.write("event: " + name + "\n");
            // 单行 data（JSON 内不含裸换行，Jackson 会转义）
            writer.write("data: " + json + "\n\n");
            writer.flush();
            if (writer.checkError()) {
                throw new ClientDisconnectedException("sse write failed", null);
            }
        } catch (ClientDisconnectedException disconnected) {
            throw disconnected;
        } catch (RuntimeException error) {
            throw new ClientDisconnectedException("sse write failed", error);
        }
    }

    /** 便捷：发送 Map 负载。 */
    public void event(String name, Map<String, ?> data) {
        event(name, (Object) data);
    }

    /** 心跳注释行。 */
    public void ping() {
        if (closed) {
            return;
        }
        try {
            writer.write(": ping\n\n");
            writer.flush();
            if (writer.checkError()) {
                throw new ClientDisconnectedException("sse ping failed", null);
            }
        } catch (ClientDisconnectedException disconnected) {
            throw disconnected;
        } catch (RuntimeException error) {
            throw new ClientDisconnectedException("sse ping failed", error);
        }
    }

    /** 结束写出（幂等）。 */
    public void close() {
        if (closed) {
            return;
        }
        closed = true;
        try {
            writer.flush();
        } catch (RuntimeException ignored) {
            // 关闭阶段的失败无需上报
        }
    }

    public boolean isClosed() {
        return closed;
    }
}
