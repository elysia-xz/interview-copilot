package com.interviewcopilot.prompt;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

/**
 * IT-PROMPT-001：{@code GET /prompts} 契约与内置模板数据（API.md §5.5）。
 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class PromptEndpointTest {

    private static final String TOKEN = "test-local-token-0123456789abcdef";

    @Autowired
    private MockMvc mockMvc;

    @Test
    void listsBuiltinTemplatesIncludingBaselineThree() throws Exception {
        mockMvc.perform(get("/prompts").header("X-ICP-Token", TOKEN))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                // V0.1 的 3 个基线模板 + V0.2 TASK-067 的 RESUME_PARSE + TASK-071 的 JD_PARSE + TASK-077 的 QA_EVIDENCE
                .andExpect(jsonPath("$.data.items.length()").value(6))
                .andExpect(jsonPath("$.data.items[0].code").value("QA_DEFAULT"))
                .andExpect(jsonPath("$.data.items[0].scene").value("QA"))
                .andExpect(jsonPath("$.data.items[0].isBuiltin").value(true))
                .andExpect(jsonPath("$.data.items[1].code").value("MOCK_INTERVIEWER"))
                .andExpect(jsonPath("$.data.items[1].scene").value("MOCK_INTERVIEW"))
                .andExpect(jsonPath("$.data.items[2].code").value("WRITTEN_TEST_TUTOR"))
                .andExpect(jsonPath("$.data.items[2].scene").value("WRITTEN_TEST"))
                .andExpect(jsonPath("$.data.items[3].code").value("RESUME_PARSE"))
                .andExpect(jsonPath("$.data.items[4].code").value("JD_PARSE"))
                .andExpect(jsonPath("$.data.items[4].scene").value("QA"))
                .andExpect(jsonPath("$.data.items[5].code").value("QA_EVIDENCE"))
                .andExpect(jsonPath("$.data.items[5].scene").value("QA"))
                .andExpect(jsonPath("$.data.items[5].variables.length()").value(5));
    }

    @Test
    void variablesAreExposedAsArray() throws Exception {
        mockMvc.perform(get("/prompts").header("X-ICP-Token", TOKEN))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items[0].variables[0]").value("question"))
                .andExpect(jsonPath("$.data.items[0].variables.length()").value(3));
    }

    @Test
    void contentContainsDeclaredVariables() throws Exception {
        mockMvc.perform(get("/prompts").header("X-ICP-Token", TOKEN))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items[0].content").value(
                        org.hamcrest.Matchers.containsString("{{question}}")))
                .andExpect(jsonPath("$.data.items[0].content").value(
                        org.hamcrest.Matchers.containsString("{{context}}")));
    }

    @Test
    void createdAtProvided() throws Exception {
        mockMvc.perform(get("/prompts").header("X-ICP-Token", TOKEN))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items[0].createdAt").isNotEmpty())
                .andExpect(jsonPath("$.traceId").isNotEmpty());
    }

    @Test
    void requiresToken() throws Exception {
        mockMvc.perform(get("/prompts"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error.code").value("SECURITY_UNAUTHORIZED"));
    }
}
