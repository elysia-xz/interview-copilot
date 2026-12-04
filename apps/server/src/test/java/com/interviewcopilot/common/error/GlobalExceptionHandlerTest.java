package com.interviewcopilot.common.error;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import com.interviewcopilot.common.api.ApiResponse;
import com.interviewcopilot.common.api.TraceIdResponseAdvice;
import com.interviewcopilot.common.logging.TraceIdFilter;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;

/**
 * IT-COMMON-001/002/003：全局异常处理与 traceId 行为。
 *
 * <p>使用 standalone MockMvc + 测试专用 Controller，避免污染生产路由。
 */
class GlobalExceptionHandlerTest {

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.standaloneSetup(new ProbeController())
                .setControllerAdvice(new GlobalExceptionHandler(), new TraceIdResponseAdvice())
                .addFilters(new TraceIdFilter())
                .build();
    }

    @Test
    void validationFailureReturns400WithFieldDetails() throws Exception {
        mockMvc.perform(post("/probe/validate")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.error.code").value("COMMON_VALIDATION_FAILED"))
                .andExpect(jsonPath("$.error.details.fields[0].field").value("name"))
                .andExpect(jsonPath("$.traceId").isNotEmpty());
    }

    @Test
    void businessExceptionMapsToItsHttpStatus() throws Exception {
        mockMvc.perform(get("/probe/missing"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.code").value("COMMON_NOT_FOUND"))
                .andExpect(jsonPath("$.data").doesNotExist());
    }

    @Test
    void unexpectedExceptionReturns500WithoutStackTrace() throws Exception {
        mockMvc.perform(get("/probe/boom"))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.error.code").value("COMMON_INTERNAL_ERROR"))
                .andExpect(jsonPath("$.error.message").value("内部错误"))
                // 不泄漏堆栈与异常类型
                .andExpect(jsonPath("$.error.message").value(org.hamcrest.Matchers.not(
                        org.hamcrest.Matchers.containsString("Exception"))));
    }

    @Test
    void successResponseCarriesTraceIdAndHeader() throws Exception {
        mockMvc.perform(get("/probe/ok"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.pong").value(true))
                .andExpect(jsonPath("$.traceId").isNotEmpty())
                .andExpect(header().exists("X-Trace-Id"));
    }

    @Test
    void traceIdDiffersBetweenRequests() throws Exception {
        String first = mockMvc.perform(get("/probe/ok"))
                .andReturn().getResponse().getHeader("X-Trace-Id");
        String second = mockMvc.perform(get("/probe/ok"))
                .andReturn().getResponse().getHeader("X-Trace-Id");

        org.assertj.core.api.Assertions.assertThat(first).isNotBlank();
        org.assertj.core.api.Assertions.assertThat(second).isNotBlank();
        org.assertj.core.api.Assertions.assertThat(first).isNotEqualTo(second);
    }

    @Test
    void businessExceptionCarriesDetails() throws Exception {
        mockMvc.perform(get("/probe/conflict"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("COMMON_CONFLICT"))
                .andExpect(jsonPath("$.error.details.requestId").value("req-1"));
    }

    // ---- 测试专用 Controller ----

    @RestController
    static class ProbeController {

        @GetMapping("/probe/ok")
        ApiResponse<Map<String, Object>> ok() {
            return ApiResponse.ok(Map.of("pong", true));
        }

        @GetMapping("/probe/missing")
        void missing() {
            throw new BusinessException(ErrorCode.COMMON_NOT_FOUND, "目标不存在");
        }

        @GetMapping("/probe/conflict")
        void conflict() {
            throw new BusinessException(
                    ErrorCode.COMMON_CONFLICT, "重复请求", Map.of("requestId", "req-1"));
        }

        @GetMapping("/probe/boom")
        void boom() {
            throw new IllegalStateException("数据库连接串 jdbc:sqlite:/secret/path 泄露");
        }

        @PostMapping("/probe/validate")
        ApiResponse<String> validate(@Valid @RequestBody Payload payload) {
            return ApiResponse.ok("ok");
        }

        record Payload(@NotBlank(message = "名称不能为空") String name) {
        }
    }
    /**
     * D-128 回归：上传超限必须映射为 413 + DOC_TOO_LARGE，而不是 500 内部错误。
     *
     * <p>该异常由 Spring 在进入 Controller 之前抛出，属于"最容易被漏映射"的一类。
     */
    @Test
    void maxUploadSizeMapsToDocTooLarge() {
        GlobalExceptionHandler handler = new GlobalExceptionHandler();
        var response = handler.handleUploadTooLarge(
                new org.springframework.web.multipart.MaxUploadSizeExceededException(5 * 1024 * 1024L));

        org.assertj.core.api.Assertions.assertThat(response.getStatusCode().value()).isEqualTo(413);
        org.assertj.core.api.Assertions.assertThat(response.getBody()).isNotNull();
        org.assertj.core.api.Assertions.assertThat(response.getBody().error().code()).isEqualTo("DOC_TOO_LARGE");
    }
}