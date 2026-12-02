package com.interviewcopilot.common.logging;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

/** UT-COMMON-003：日志脱敏规则。 */
class LogMaskerTest {

    @Test
    void masksOpenAiStyleKey() {
        String masked = LogMasker.mask("using key sk-abc123def456ghi789 for request");
        assertThat(masked).doesNotContain("abc123def456ghi789");
        assertThat(masked).contains("sk-****");
    }

    @Test
    void masksBearerToken() {
        String masked = LogMasker.mask("Authorization: Bearer eyJhbGciOiJIUzI1NiJ9.payload.sig");
        assertThat(masked).doesNotContain("eyJhbGciOiJIUzI1NiJ9");
        assertThat(masked).contains("Bearer ****");
    }

    @Test
    void masksApiKeyHeaders() {
        assertThat(LogMasker.mask("x-api-key: abcdef123456"))
                .isEqualTo("x-api-key: ****");
        assertThat(LogMasker.mask("api-key=abcdef123456"))
                .isEqualTo("api-key=****");
    }

    @Test
    void masksLocalTokenHeader() {
        String masked = LogMasker.mask("X-ICP-Token: 9f8e7d6c5b4a3210");
        assertThat(masked).doesNotContain("9f8e7d6c5b4a3210");
        assertThat(masked).contains("X-ICP-Token: ****");
    }

    @Test
    void masksLongHexSecrets() {
        String hex = "a".repeat(64);
        String masked = LogMasker.mask("token=" + hex);
        assertThat(masked).doesNotContain(hex);
        assertThat(masked).contains("****");
    }

    @Test
    void masksWindowsUserPath() {
        String masked = LogMasker.mask("C:\\Users\\Lenovo\\AppData\\Roaming");
        assertThat(masked).doesNotContain("Lenovo");
        assertThat(masked).contains("C:\\Users\\****\\");
    }

    @Test
    void keepsOrdinaryTextIntact() {
        String text = "chat session 12 created, messages=3";
        assertThat(LogMasker.mask(text)).isEqualTo(text);
    }

    @Test
    void nullAndEmptyAreSafe() {
        assertThat(LogMasker.mask(null)).isNull();
        assertThat(LogMasker.mask("")).isEmpty();
    }

    @Test
    void hintReturnsLastFourChars() {
        assertThat(LogMasker.hint("sk-abcdef1234")).isEqualTo("1234");
        assertThat(LogMasker.hint("abc")).isEqualTo("****");
        assertThat(LogMasker.hint(null)).isEqualTo("****");
    }
}
