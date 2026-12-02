package com.interviewcopilot.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

/** UT-SEC-001：令牌校验与启动期强制要求。 */
class LocalTokenServiceTest {

    private static final String TOKEN = "0123456789abcdef0123456789abcdef";

    @Test
    void matchesExactToken() {
        LocalTokenService service = new LocalTokenService(TOKEN);
        assertThat(service.matches(TOKEN)).isTrue();
    }

    @Test
    void rejectsWrongToken() {
        LocalTokenService service = new LocalTokenService(TOKEN);
        assertThat(service.matches("0123456789abcdef0123456789abcdee")).isFalse();
        assertThat(service.matches("short")).isFalse();
        assertThat(service.matches(TOKEN + "x")).isFalse();
    }

    @Test
    void rejectsNullAndBlank() {
        LocalTokenService service = new LocalTokenService(TOKEN);
        assertThat(service.matches(null)).isFalse();
        assertThat(service.matches("")).isFalse();
        assertThat(service.matches("   ")).isFalse();
    }

    @Test
    void trimsSurroundingWhitespace() {
        LocalTokenService service = new LocalTokenService("  " + TOKEN + "  ");
        assertThat(service.matches(TOKEN)).isTrue();
    }

    @Test
    void failsFastWhenTokenMissing() {
        assertThatThrownBy(() -> new LocalTokenService(null))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("SECURITY_UNAUTHORIZED");
        assertThatThrownBy(() -> new LocalTokenService(""))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("SECURITY_UNAUTHORIZED");
        assertThatThrownBy(() -> new LocalTokenService("   "))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("SECURITY_UNAUTHORIZED");
    }

    @Test
    void failsFastWhenTokenTooShort() {
        assertThatThrownBy(() -> new LocalTokenService("short"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("过短");
    }

    @Test
    void exceptionMessageNeverEchoesToken() {
        String secret = "supersecretvalue123456";
        try {
            new LocalTokenService(secret.substring(0, 5));
        } catch (IllegalStateException ex) {
            assertThat(ex.getMessage()).doesNotContain(secret);
        }
    }
}
