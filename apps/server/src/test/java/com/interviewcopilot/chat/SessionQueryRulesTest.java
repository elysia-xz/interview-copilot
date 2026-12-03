package com.interviewcopilot.chat;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

import com.interviewcopilot.common.error.BusinessException;
import com.interviewcopilot.common.error.ErrorCode;

/**
 * UT-SESS-002：分页参数归一化与 keyword LIKE 转义。
 */
class SessionQueryRulesTest {

    @Test
    void pageMustBeAtLeastOne() {
        assertThat(SessionService.normalizePage(1)).isEqualTo(1);
        assertThat(SessionService.normalizePage(99)).isEqualTo(99);
        assertThatThrownBy(() -> SessionService.normalizePage(0))
                .isInstanceOf(BusinessException.class)
                .satisfies(error -> assertThat(((BusinessException) error).code())
                        .isEqualTo(ErrorCode.COMMON_VALIDATION_FAILED));
        assertThatThrownBy(() -> SessionService.normalizePage(-5))
                .isInstanceOf(BusinessException.class);
    }

    @Test
    void sizeMustBeBetweenOneAndHundred() {
        assertThat(SessionService.normalizeSize(1)).isEqualTo(1);
        assertThat(SessionService.normalizeSize(20)).isEqualTo(20);
        assertThat(SessionService.normalizeSize(100)).isEqualTo(100);
        assertThatThrownBy(() -> SessionService.normalizeSize(0)).isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> SessionService.normalizeSize(101)).isInstanceOf(BusinessException.class);
    }

    @Test
    void blankKeywordBecomesNull() {
        assertThat(SessionService.escapeLike(null)).isNull();
        assertThat(SessionService.escapeLike("")).isNull();
        assertThat(SessionService.escapeLike("   ")).isNull();
    }

    @Test
    void keywordIsWrappedWithWildcards() {
        assertThat(SessionService.escapeLike("JVM")).isEqualTo("%JVM%");
        assertThat(SessionService.escapeLike("  内存  ")).isEqualTo("%内存%");
    }

    @Test
    void wildcardsInKeywordAreEscaped() {
        // % 必须被转义，否则用户输入 "%" 会匹配全部
        assertThat(SessionService.escapeLike("%")).isEqualTo("%\\%%");
        assertThat(SessionService.escapeLike("_")).isEqualTo("%\\_%");
        assertThat(SessionService.escapeLike("a%b_c")).isEqualTo("%a\\%b\\_c%");
    }

    @Test
    void backslashIsEscapedFirst() {
        // 若先转义 % 再转义 \，会产生 \\% 的错误结果
        assertThat(SessionService.escapeLike("a\\b")).isEqualTo("%a\\\\b%");
        assertThat(SessionService.escapeLike("\\%")).isEqualTo("%\\\\\\%%");
    }
}
