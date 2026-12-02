package com.interviewcopilot.common.logging;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

import org.junit.jupiter.api.Test;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.test.context.SpringBootTest;

/**
 * 端到端验证：真实 logback 配置（{@code %maskedMsg}）写出的日志文件中，密钥被脱敏。
 *
 * <p>日志输出到 {@code ./logs/server.log}（由 {@code logback-spring.xml} 的
 * {@code ICP_LOG_DIR:-./logs} 决定），该目录已被 .gitignore 忽略。
 */
@SpringBootTest
class LogMaskingIntegrationTest {

    private static final String RAW_SK = "sk-abcdefSECRET123456";
    private static final String RAW_BEARER = "abcdefBEARERTOKEN123";
    private static final String RAW_API_KEY = "APIKEYVALUE987654";

    @Test
    void secretsAreMaskedInWrittenLogFile() throws Exception {
        Logger probe = LoggerFactory.getLogger("com.interviewcopilot.probe");
        probe.info("probe secret sk={} bearer=Bearer {} apiKey=x-api-key: {}",
                RAW_SK, RAW_BEARER, RAW_API_KEY);

        Path logFile = Paths.get("logs", "server.log");
        assertThat(Files.exists(logFile)).as("日志文件应已生成：%s", logFile.toAbsolutePath()).isTrue();

        String content = Files.readString(logFile, StandardCharsets.UTF_8);
        assertThat(content).doesNotContain(RAW_SK);
        assertThat(content).doesNotContain(RAW_BEARER);
        assertThat(content).doesNotContain(RAW_API_KEY);
        assertThat(content).contains("sk-****");
    }
}
