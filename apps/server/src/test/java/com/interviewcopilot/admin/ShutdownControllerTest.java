package com.interviewcopilot.admin;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Duration;

import org.awaitility.Awaitility;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import com.interviewcopilot.common.api.TraceIdResponseAdvice;
import com.interviewcopilot.common.error.GlobalExceptionHandler;
import com.interviewcopilot.common.logging.TraceIdFilter;
import com.interviewcopilot.security.LocalTokenFilter;
import com.interviewcopilot.security.LocalTokenService;

/**
 * IT-HOST-002：{@code /admin/shutdown} 的鉴权、幂等与上下文关闭。
 *
 * <p>使用 standalone MockMvc + mock 的 ApplicationContext，避免测试上下文被真的关闭。
 */
class ShutdownControllerTest {

    private static final String TOKEN = "0123456789abcdef0123456789abcdef";

    private ConfigurableApplicationContext context;
    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        context = Mockito.mock(ConfigurableApplicationContext.class);
        LocalTokenService tokenService = new LocalTokenService(TOKEN);
        mockMvc = MockMvcBuilders.standaloneSetup(new ShutdownController(context))
                .setControllerAdvice(new GlobalExceptionHandler(), new TraceIdResponseAdvice())
                .addFilters(
                        new TraceIdFilter(),
                        new LocalTokenFilter(tokenService, new com.fasterxml.jackson.databind.ObjectMapper()))
                .build();
    }

    @AfterEach
    void tearDown() {
        Mockito.reset(context);
    }

    @Test
    void rejectsWithoutToken() throws Exception {
        mockMvc.perform(post("/admin/shutdown"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error.code").value("SECURITY_UNAUTHORIZED"));

        Mockito.verify(context, Mockito.never()).close();
    }

    @Test
    void rejectsWithWrongToken() throws Exception {
        mockMvc.perform(post("/admin/shutdown").header("X-ICP-Token", "wrong-token-value"))
                .andExpect(status().isUnauthorized());

        Mockito.verify(context, Mockito.never()).close();
    }

    @Test
    void acceptsWithTokenAndClosesContextAsynchronously() throws Exception {
        mockMvc.perform(post("/admin/shutdown").header("X-ICP-Token", TOKEN))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.ok").value(true))
                .andExpect(jsonPath("$.data.firstRequest").value(true));

        Awaitility.await().atMost(Duration.ofSeconds(3)).untilAsserted(() ->
                Mockito.verify(context, Mockito.timeout(2000).times(1)).close());
    }

    @Test
    void repeatedCallsAreIdempotentAndCloseOnlyOnce() throws Exception {
        mockMvc.perform(post("/admin/shutdown").header("X-ICP-Token", TOKEN))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.firstRequest").value(true));

        mockMvc.perform(post("/admin/shutdown").header("X-ICP-Token", TOKEN))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.ok").value(true))
                .andExpect(jsonPath("$.data.firstRequest").value(false));

        Thread.sleep(800);
        Mockito.verify(context, Mockito.times(1)).close();
    }

    @Test
    void responseContainsTraceId() throws Exception {
        String body = mockMvc.perform(post("/admin/shutdown").header("X-ICP-Token", TOKEN))
                .andReturn().getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8);
        assertThat(body).contains("traceId");
    }
}
