package com.interviewcopilot.stt.adapter;

/**
 * STT 协议适配器 SPI（TASK-085 / ADR-025）。
 *
 * <p>与 LLM 的 {@code AiProtocolAdapter} 完全独立：LLM 是“消息 → 流式事件”，
 * STT 是“二进制音频 → 文本”。实现不得落盘音频、不得把音频/转写全文写入日志。
 */
public interface SttProtocolAdapter {

    /** 该适配器支持的协议。 */
    SttProtocol protocol();

    /** 执行一次轮次式转写（不流式、不落盘）。 */
    SttResult transcribe(SttRuntimeConfig config, SttAudio audio);
}
