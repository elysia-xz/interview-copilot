package com.interviewcopilot.job;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.SpyBean;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

import com.interviewcopilot.ai.AiAdapterFactory;
import com.interviewcopilot.ai.adapter.AiProtocolAdapter;
import com.interviewcopilot.ai.adapter.ProviderProtocol;
import com.interviewcopilot.ai.adapter.model.AiChatRequest;
import com.interviewcopilot.ai.adapter.model.AiStreamEvent;
import com.interviewcopilot.ai.adapter.model.CancellationToken;
import com.interviewcopilot.ai.adapter.model.ProviderRuntimeConfig;

/**
 * IT-JOB-005：JD 解析端点契约（TASK-071）。
 *
 * <p>覆盖：令牌保护、成功返回解析后的岗位详情、模型输出非法时 422 + FAILED。
 */
@SpringBootTest
@AutoConfigureMockMvc
class JobParseEndpointTest {

    private static final String TOKEN = "test-local-token-0123456789abcdef";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JdbcTemplate jdbc;

    @SpyBean
    private AiAdapterFactory adapterFactory;

    private String modelResponse;

    @BeforeEach
    void setUp() {
        jdbc.update("DELETE FROM job_requirement");
        jdbc.update("DELETE FROM job_profile");
        jdbc.update("INSERT OR REPLACE INTO app_setting (setting_key, setting_value) "
                + "VALUES ('ai.defaultProviderId','1')");
        jdbc.update("INSERT OR REPLACE INTO app_setting (setting_key, setting_value) "
                + "VALUES ('ai.defaultModelKey','gpt-4o-mini')");

        modelResponse = """
                {"seniority":"MID","yearsRequired":3,"domain":"电商","requirements":[
                  {"category":"MUST","skill":"Java"},
                  {"category":"NICE","skill":"Kafka"}
                ]}
                """;
        AiProtocolAdapter adapter = Mockito.mock(AiProtocolAdapter.class);
        Mockito.doAnswer(invocation -> {
            @SuppressWarnings("unchecked")
            java.util.function.Consumer<AiStreamEvent> sink = invocation.getArgument(2);
            sink.accept(new AiStreamEvent.TextDelta(modelResponse));
            sink.accept(new AiStreamEvent.Completed("stop"));
            return null;
        }).when(adapter).streamChat(
                Mockito.any(ProviderRuntimeConfig.class),
                Mockito.any(AiChatRequest.class),
                Mockito.any(),
                Mockito.any(CancellationToken.class));
        Mockito.doReturn(adapter).when(adapterFactory).adapterFor(Mockito.any(ProviderProtocol.class));
        Mockito.doReturn(new ProviderRuntimeConfig(
                        1L, "openai", ProviderProtocol.OPENAI_COMPATIBLE,
                        "https://stub.local/v1", "stub-key", "gpt-4o-mini",
                        Map.of(), 0.0, null))
                .when(adapterFactory).runtimeConfig(Mockito.anyLong(), Mockito.anyString());
    }

    private long createJob() throws Exception {
        mockMvc.perform(post("/jobs").header("X-ICP-Token", TOKEN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"Java 后端\",\"rawText\":\"岗位要求：精通 Java，熟悉 Kafka 优先\"}"))
                .andExpect(status().isOk());
        return jdbc.queryForObject("SELECT id FROM job_profile ORDER BY id DESC LIMIT 1", Long.class);
    }

    @Test
    void parsesJobThroughEndpoint() throws Exception {
        long id = createJob();

        mockMvc.perform(post("/jobs/" + id + "/parse").header("X-ICP-Token", TOKEN))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.job.parseStatus").value("PARSED"))
                .andExpect(jsonPath("$.data.job.seniority").value("MID"))
                .andExpect(jsonPath("$.data.requirements.length()").value(2))
                .andExpect(jsonPath("$.data.requirements[0].category").value("MUST"))
                .andExpect(jsonPath("$.data.requirements[0].skill").value("Java"))
                .andExpect(jsonPath("$.data.requirements[1].category").value("NICE"));
    }

    @Test
    void invalidModelJsonReturns422AndFailedStatus() throws Exception {
        long id = createJob();
        modelResponse = "这不是 JSON";

        mockMvc.perform(post("/jobs/" + id + "/parse").header("X-ICP-Token", TOKEN))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.code").value("PROFILE_PARSE_FAILED"));

        String status = jdbc.queryForObject(
                "SELECT parse_status FROM job_profile WHERE id = ?", String.class, id);
        org.assertj.core.api.Assertions.assertThat(status).isEqualTo("FAILED");
    }

    @Test
    void requiresToken() throws Exception {
        long id = createJob();

        mockMvc.perform(post("/jobs/" + id + "/parse"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error.code").value("SECURITY_UNAUTHORIZED"));
    }
}
