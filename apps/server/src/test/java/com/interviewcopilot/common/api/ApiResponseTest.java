package com.interviewcopilot.common.api;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.interviewcopilot.common.error.ErrorCode;

import org.junit.jupiter.api.Test;

/** UT-COMMON-002：统一信封的序列化形状。 */
class ApiResponseTest {

    private final ObjectMapper mapper = new ObjectMapper();

    @Test
    void successHasDataButNoErrorField() throws Exception {
        ApiResponse<String> response = ApiResponse.ok("hello", "trace-1");
        String json = mapper.writeValueAsString(response);

        assertThat(json).contains("\"success\":true");
        assertThat(json).contains("\"data\":\"hello\"");
        assertThat(json).contains("\"traceId\":\"trace-1\"");
        assertThat(json).doesNotContain("\"error\"");
    }

    @Test
    void failureHasErrorButNoDataField() throws Exception {
        ApiError error = ApiError.of(ErrorCode.COMMON_NOT_FOUND.name(), "不存在");
        ApiResponse<Void> response = ApiResponse.fail(error, "trace-2");
        String json = mapper.writeValueAsString(response);

        assertThat(json).contains("\"success\":false");
        assertThat(json).contains("\"code\":\"COMMON_NOT_FOUND\"");
        assertThat(json).contains("\"traceId\":\"trace-2\"");
        assertThat(json).doesNotContain("\"data\"");
    }

    @Test
    void errorDetailsAlwaysSerializedAsObject() throws Exception {
        ApiError error = new ApiError(ErrorCode.COMMON_CONFLICT.name(), "冲突", null);
        String json = mapper.writeValueAsString(error);
        assertThat(json).contains("\"details\":{}");
    }

    @Test
    void pageResultShape() throws Exception {
        PageResult<String> page = PageResult.of(java.util.List.of("a", "b"), 42L, 1, 20);
        String json = mapper.writeValueAsString(page);

        assertThat(json).contains("\"items\":[\"a\",\"b\"]");
        assertThat(json).contains("\"total\":42");
        assertThat(json).contains("\"page\":1");
        assertThat(json).contains("\"size\":20");
    }

    @Test
    void emptyPage() {
        PageResult<String> page = PageResult.empty(2, 10);
        assertThat(page.items()).isEmpty();
        assertThat(page.total()).isZero();
        assertThat(page.page()).isEqualTo(2);
    }
}
