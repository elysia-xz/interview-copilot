package com.interviewcopilot.stt.adapter;

/**
 * 待转写音频（仅内存中的一轮录音，**不写磁盘、不入日志**）。
 *
 * @param data     音频字节（调用方负责在请求结束后丢弃）
 * @param filename 文件名（只用于 multipart 的 filename，不落盘）
 * @param mimeType 规范化后的 MIME 类型
 */
public record SttAudio(byte[] data, String filename, String mimeType) {

    @Override
    public String toString() {
        // 防止误把音频字节打印到日志
        return "SttAudio[size=" + (data == null ? 0 : data.length)
                + ", mimeType=" + mimeType + "]";
    }
}
