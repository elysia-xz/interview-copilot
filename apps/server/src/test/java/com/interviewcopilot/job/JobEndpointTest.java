package com.interviewcopilot.job;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

/**
 * IT-JOB-002：岗位端点契约（TASK-070）。
 *
 * <p>覆盖：令牌、创建/读取/激活/删除、类别校验的 HTTP 状态码、404 语义。
 */
@SpringBootTest
@AutoConfigureMockMvc
class JobEndpointTest {

    private static final String TOKEN = "test-local-token-0123456789abcdef";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JdbcTemplate jdbc;

    @BeforeEach
    void clean() {
        jdbc.update("DELETE FROM job_requirement");
        jdbc.update("DELETE FROM job_profile");
    }

    @Test
    void requiresToken() throws Exception {
        mockMvc.perform(get("/jobs")).andExpect(status().isUnauthorized());
    }

    @Test
    void createsReadsActivatesAndDeletes() throws Exception {
        mockMvc.perform(post("/jobs").header("X-ICP-Token", TOKEN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"title":"Java 后端","company":"某公司","seniority":"MID","yearsRequired":3,
                                 "rawText":"负责后端开发",
                                 "requirements":[{"category":"MUST","skill":"Java"},
                                                 {"category":"NICE","skill":"Kafka"}]}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.job.title").value("Java 后端"))
                .andExpect(jsonPath("$.data.job.active").value(true))
                .andExpect(jsonPath("$.data.requirements.length()").value(2));

        Long id = jdbc.queryForObject("SELECT id FROM job_profile LIMIT 1", Long.class);

        mockMvc.perform(get("/jobs").header("X-ICP-Token", TOKEN))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items.length()").value(1));

        mockMvc.perform(get("/jobs/" + id).header("X-ICP-Token", TOKEN))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.job.requirementCount").value(2));

        mockMvc.perform(delete("/jobs/" + id).header("X-ICP-Token", TOKEN))
                .andExpect(status().isOk());

        mockMvc.perform(get("/jobs/" + id).header("X-ICP-Token", TOKEN))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.code").value("JOB_NOT_FOUND"));
    }

    @Test
    void rejectsIllegalCategoryWith400() throws Exception {
        mockMvc.perform(post("/jobs").header("X-ICP-Token", TOKEN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"Java\"}"))
                .andExpect(status().isOk());
        Long id = jdbc.queryForObject("SELECT id FROM job_profile LIMIT 1", Long.class);

        mockMvc.perform(post("/jobs/" + id + "/requirements").header("X-ICP-Token", TOKEN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"category\":\"MUST_HAVE\",\"skill\":\"Java\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("COMMON_VALIDATION_FAILED"));
    }

    @Test
    void confirmsRequirementThroughEndpoint() throws Exception {
        mockMvc.perform(post("/jobs").header("X-ICP-Token", TOKEN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"Java\",\"requirements\":[{\"category\":\"MUST\",\"skill\":\"Redis\"}]}"))
                .andExpect(status().isOk());
        Long requirementId = jdbc.queryForObject("SELECT id FROM job_requirement LIMIT 1", Long.class);

        mockMvc.perform(patch("/jobs/requirements/" + requirementId + "/confirm")
                        .header("X-ICP-Token", TOKEN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"CONFIRMED\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.confirmStatus").value("CONFIRMED"));
    }
}
