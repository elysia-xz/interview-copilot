package com.interviewcopilot.common.logging;

import ch.qos.logback.classic.pattern.ClassicConverter;
import ch.qos.logback.classic.spi.ILoggingEvent;

/**
 * Logback 转换器：对消息做脱敏后再输出。
 *
 * <p>在 {@code logback-spring.xml} 注册为 {@code %maskedMsg}，替代 {@code %msg}，
 * 使控制台与文件 appender 都走同一脱敏逻辑（基线 §9.7）。
 */
public class MaskingConverter extends ClassicConverter {

    @Override
    public String convert(ILoggingEvent event) {
        return LogMasker.mask(event.getFormattedMessage());
    }
}
