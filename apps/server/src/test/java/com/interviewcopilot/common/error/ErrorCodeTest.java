package com.interviewcopilot.common.error;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import org.junit.jupiter.api.Test;

/** UT-COMMON-001：错误码枚举唯一性、数量与 HTTP 映射（对照 API.md §3.1）。 */
class ErrorCodeTest {

    /** API.md §3.1 的完整映射（V0.1 22 项 + V0.2 追加），新增/删改必须先改基线文档。 */
    private static final Map<ErrorCode, Integer> EXPECTED_HTTP = Map.ofEntries(
            Map.entry(ErrorCode.OK, 200),
            Map.entry(ErrorCode.COMMON_INTERNAL_ERROR, 500),
            Map.entry(ErrorCode.COMMON_VALIDATION_FAILED, 400),
            Map.entry(ErrorCode.COMMON_NOT_FOUND, 404),
            Map.entry(ErrorCode.COMMON_CONFLICT, 409),
            Map.entry(ErrorCode.COMMON_DB_BUSY, 503),
            Map.entry(ErrorCode.SECURITY_UNAUTHORIZED, 401),
            Map.entry(ErrorCode.SECURITY_FORBIDDEN, 403),
            Map.entry(ErrorCode.AI_PROVIDER_NOT_FOUND, 404),
            Map.entry(ErrorCode.AI_PROVIDER_DISABLED, 409),
            Map.entry(ErrorCode.AI_PROVIDER_AUTH_FAILED, 502),
            Map.entry(ErrorCode.AI_PROVIDER_RATE_LIMITED, 429),
            Map.entry(ErrorCode.AI_PROVIDER_TIMEOUT, 504),
            Map.entry(ErrorCode.AI_PROVIDER_CONNECT_FAILED, 502),
            Map.entry(ErrorCode.AI_PROVIDER_BAD_RESPONSE, 502),
            Map.entry(ErrorCode.AI_PROVIDER_CONTEXT_TOO_LONG, 413),
            Map.entry(ErrorCode.AI_STREAM_INTERRUPTED, 502),
            Map.entry(ErrorCode.AI_CANCELLED, 499),
            Map.entry(ErrorCode.CONFIG_KEY_UNAVAILABLE, 409),
            Map.entry(ErrorCode.CONFIG_CREDENTIAL_WRITE_FAILED, 500),
            Map.entry(ErrorCode.CONFIG_CREDENTIAL_DELETE_FAILED, 500),
            // V0.2（ADR-021/023）：文档导入与个人资料 / 岗位
            Map.entry(ErrorCode.DOC_UNSUPPORTED_TYPE, 415),
            Map.entry(ErrorCode.DOC_TOO_LARGE, 413),
            Map.entry(ErrorCode.PROFILE_RESUME_NOT_FOUND, 404),
            Map.entry(ErrorCode.PROFILE_PARSE_FAILED, 422),
            Map.entry(ErrorCode.JOB_NOT_FOUND, 404),
            Map.entry(ErrorCode.MATCH_NOT_READY, 404),
            Map.entry(ErrorCode.INTERVIEW_SESSION_CLOSED, 409),
            Map.entry(ErrorCode.DB_MIGRATION_FAILED, 500));

    @Test
    void hasExactly29Codes() {
        assertThat(ErrorCode.values()).hasSize(29);
    }

    @Test
    void namesAreUnique() {
        Set<String> names = java.util.Arrays.stream(ErrorCode.values())
                .map(Enum::name)
                .collect(Collectors.toSet());
        assertThat(names).hasSize(ErrorCode.values().length);
    }

    @Test
    void httpStatusMatchesApiContract() {
        assertThat(ErrorCode.values()).containsExactlyInAnyOrderElementsOf(EXPECTED_HTTP.keySet());
        for (Map.Entry<ErrorCode, Integer> entry : EXPECTED_HTTP.entrySet()) {
            assertThat(entry.getKey().httpStatus())
                    .as("HTTP 映射不符：%s", entry.getKey().name())
                    .isEqualTo(entry.getValue());
        }
    }

    @Test
    void everyCodeHasChineseDefaultMessage() {
        for (ErrorCode code : ErrorCode.values()) {
            assertThat(code.defaultMessage()).isNotBlank();
        }
    }
}
