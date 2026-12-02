package com.interviewcopilot.security.credential;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

/** UT-CRED-001：target 构造/前缀校验、provider code 规则、keyHint 规则与脱敏。 */
class MaskUtilTest {

    @Test
    void targetFollowsBaselineFormat() {
        assertThat(MaskUtil.targetFor("openai")).isEqualTo("InterviewCopilot:ai-provider:openai");
        assertThat(MaskUtil.targetFor("openai-compatible"))
                .isEqualTo("InterviewCopilot:ai-provider:openai-compatible");
        assertThat(MaskUtil.targetFor("p1")).startsWith(MaskUtil.TARGET_PREFIX);
    }

    @Test
    void usernameIsFixed() {
        assertThat(MaskUtil.CREDENTIAL_USERNAME).isEqualTo("interview-copilot");
    }

    @Test
    void rejectsIllegalProviderCode() {
        for (String bad : new String[] { null, "", " ", "OpenAI", "open_ai", "-leading", "a".repeat(65), "中文" }) {
            assertThat(MaskUtil.isValidProviderCode(bad)).as("应判为非法：%s", bad).isFalse();
            assertThatThrownBy(() -> MaskUtil.targetFor(bad))
                    .as("构造 target 应抛错：%s", bad)
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessage("非法的 provider code");
            // 异常信息必须为固定文案，不回显任何输入内容
            if (bad != null && !bad.isBlank()) {
                assertThatThrownBy(() -> MaskUtil.targetFor(bad))
                        .hasMessageNotContaining(bad);
            }
        }
    }

    @Test
    void acceptsLegalProviderCode() {
        for (String ok : new String[] { "a", "openai", "openai-compatible", "p-1", "0abc", "a".repeat(64) }) {
            assertThat(MaskUtil.isValidProviderCode(ok)).as("应判为合法：%s", ok).isTrue();
        }
    }

    @Test
    void keyHintReturnsLastFourWhenLongEnough() {
        assertThat(MaskUtil.keyHint("sk-abcdefgh1234")).isEqualTo("1234");
        assertThat(MaskUtil.keyHint("12345678")).isEqualTo("5678");
        assertThat(MaskUtil.keyHint("1234567")).isNull(); // 长度 7 < 8 → 不给提示
    }

    @Test
    void keyHintIsNullForShortOrMissingKey() {
        assertThat(MaskUtil.keyHint(null)).isNull();
        assertThat(MaskUtil.keyHint("")).isNull();
        assertThat(MaskUtil.keyHint("abc")).isNull();
    }

    @Test
    void maskHidesSecret() {
        String masked = MaskUtil.mask("key=sk-abcdefgh1234");
        assertThat(masked).doesNotContain("sk-abcdefgh1234");
        assertThat(masked).contains("sk-****");
    }

    @Test
    void hasTextRejectsBlank() {
        assertThat(MaskUtil.hasText("x")).isTrue();
        assertThat(MaskUtil.hasText("  ")).isFalse();
        assertThat(MaskUtil.hasText(null)).isFalse();
    }
}
