package com.interviewcopilot.security;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import com.interviewcopilot.common.api.ApiResponse;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * IT-SEC-001/002/003：令牌过滤器与 CORS 行为。
 *
 * <p>测试令牌来自 {@code src/test/resources/application.properties}。
 * 受保护端点用测试内定义的 {@code /probe/secure} 模拟（尚无业务端点）。
 */
@SpringBootTest
@AutoConfigureMockMvc
class LocalTokenFilterTest {

    static final String TOKEN = "test-local-token-0123456789abcdef";

    @Autowired
    private MockMvc mockMvc;

    @TestConfiguration
    static class ProbeConfig {
        @Bean
        ProbeController probeController() {
            return new ProbeController();
        }
    }

    @RestController
    static class ProbeController {
        @GetMapping("/probe/secure")
        ApiResponse<String> secure() {
            return ApiResponse.ok("secret-ok");
        }
    }

    @Test
    void rejectsMissingTokenWithUnifiedEnvelope() throws Exception {
        mockMvc.perform(get("/probe/secure"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.error.code").value("SECURITY_UNAUTHORIZED"))
                .andExpect(jsonPath("$.data").doesNotExist())
                .andExpect(jsonPath("$.traceId").isNotEmpty());
    }

    @Test
    void rejectsWrongToken() throws Exception {
        mockMvc.perform(get("/probe/secure").header("X-ICP-Token", "wrong-token-value"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error.code").value("SECURITY_UNAUTHORIZED"));
    }

    @Test
    void acceptsCorrectToken() throws Exception {
        mockMvc.perform(get("/probe/secure").header("X-ICP-Token", TOKEN))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data").value("secret-ok"));
    }

    @Test
    void healthIsPublic() throws Exception {
        mockMvc.perform(get("/health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.status").value("UP"));
    }

    @Test
    void optionsPreflightIsNotBlockedByTokenFilter() throws Exception {
        MvcResult result = mockMvc.perform(options("/probe/secure")
                        
                        .header("Origin", "http://localhost:5173")
                        .header("Access-Control-Request-Method", "GET")
                        .header("Access-Control-Request-Headers", "X-ICP-Token"))
                .andReturn();

        assertThat(result.getResponse().getStatus()).isNotEqualTo(401);
    }

    @Test
    void corsAllowsDevOrigin() throws Exception {
        mockMvc.perform(options("/probe/secure")
                        
                        .header("Origin", "http://localhost:5173")
                        .header("Access-Control-Request-Method", "GET")
                        .header("Access-Control-Request-Headers", "X-ICP-Token"))
                .andExpect(status().isOk())
                .andExpect(header().string("Access-Control-Allow-Origin", "http://localhost:5173"));
    }

    @Test
    void corsAllowsNullOriginForFileProtocol() throws Exception {
        mockMvc.perform(options("/probe/secure")
                        
                        .header("Origin", "null")
                        .header("Access-Control-Request-Method", "GET")
                        .header("Access-Control-Request-Headers", "X-ICP-Token"))
                .andExpect(status().isOk())
                .andExpect(header().string("Access-Control-Allow-Origin", "null"));
    }

    @Test
    void corsRejectsUnknownOrigin() throws Exception {
        mockMvc.perform(options("/probe/secure")
                        
                        .header("Origin", "https://evil.example")
                        .header("Access-Control-Request-Method", "GET"))
                .andExpect(status().isForbidden())
                .andExpect(header().doesNotExist("Access-Control-Allow-Origin"));
    }

    @Test
    void tokenIsNeverEchoedInResponse() throws Exception {
        MvcResult result = mockMvc.perform(get("/probe/secure"))
                .andReturn();
        assertThat(result.getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8))
                .doesNotContain(TOKEN);
    }

    @Test
    void jsonContentTypeOnUnauthorized() throws Exception {
        mockMvc.perform(get("/probe/secure"))
                .andExpect(status().isUnauthorized())
                .andExpect(result -> assertThat(result.getResponse().getContentType())
                        .contains(MediaType.APPLICATION_JSON_VALUE));
    }
}
