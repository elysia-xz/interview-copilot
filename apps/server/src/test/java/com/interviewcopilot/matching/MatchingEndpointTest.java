package com.interviewcopilot.matching;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import com.interviewcopilot.job.JobService;

/**
 * IT-MATCH-001：匹配分析端点与五状态（TASK-073）。
 *
 * <p>覆盖：五状态全部出现、证据 fact_id 正确、已删除/推断事实不参与、REJECTED 要求排除、
 * 无证据不出证据强度、文案不出现"不具备"、分析只读不落库（持久化属 TASK-074）。
 */
@SpringBootTest
@AutoConfigureMockMvc
class MatchingEndpointTest {

    private static final String TOKEN = "test-local-token-0123456789abcdef";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private JobService jobService;

    @BeforeEach
    void clean() {
        jdbc.update("DELETE FROM profile_job_match");
        jdbc.update("DELETE FROM project_fact");
        jdbc.update("DELETE FROM project_experience");
        jdbc.update("DELETE FROM work_experience");
        jdbc.update("DELETE FROM resume_document");
        jdbc.update("DELETE FROM job_requirement");
        jdbc.update("DELETE FROM job_profile");
    }

    private long insertResume() {
        jdbc.update("INSERT INTO resume_document (title, source_type, content_text) "
                + "VALUES ('匹配测试简历','TEXT','简历正文')");
        return jdbc.queryForObject(
                "SELECT id FROM resume_document ORDER BY id DESC LIMIT 1", Long.class);
    }

    private long insertFact(
            long resumeId, String category, String content, String techTerms,
            String sourceType, String confirmStatus) {
        jdbc.update("""
                INSERT INTO project_fact
                    (resume_id, category, content, tech_terms, source_type, confirm_status)
                VALUES (?, ?, ?, ?, ?, ?)
                """, resumeId, category, content, techTerms, sourceType, confirmStatus);
        return jdbc.queryForObject(
                "SELECT id FROM project_fact WHERE resume_id = ? AND content = ?",
                Long.class, resumeId, content);
    }

    private long createJobWithFiveRequirements() {
        JobService.JobDetail created = jobService.create(new JobService.JobCommand(
                "Java 后端", "某公司", "岗位要求：Redis、Kafka、Go、Docker、Python", null, null, null,
                List.of(
                        new JobService.RequirementCommand("MUST", "Redis", null, null),
                        new JobService.RequirementCommand("NICE", "Kafka", null, null),
                        new JobService.RequirementCommand("EXPERIENCE", "Go", null, null),
                        new JobService.RequirementCommand("DOMAIN", "Docker", null, null),
                        new JobService.RequirementCommand("SOFT", "Python", null, null))));
        return created.job().getId();
    }

    private String body(long resumeId, long jobId) {
        return "{\"resumeId\":" + resumeId + ",\"jobId\":" + jobId + "}";
    }

    @Test
    void analyzesAllFiveStatusesAndPersists() throws Exception {
        long resumeId = insertResume();
        long jobId = createJobWithFiveRequirements();

        long redisFact = insertFact(resumeId, "RESPONSIBILITY",
                "负责支付系统缓存重构，使用 Redis 分布式锁解决重复支付问题", "Redis",
                "USER_CONFIRMED", "CONFIRMED");
        long redisRequirement = jdbc.queryForObject(
                "SELECT id FROM job_requirement WHERE job_id = ? AND skill = 'Redis'",
                Long.class, jobId);
        long kafkaFact = insertFact(resumeId, "TECH_USAGE", "熟悉 Kafka", "Kafka",
                "USER_CONFIRMED", "CONFIRMED");
        insertFact(resumeId, "TECH_USAGE", "AI 推断：熟悉 Kafka", "Kafka", "AI_INFERRED", "CONFIRMED");
        long dockerFact = insertFact(resumeId, "TECH_USAGE", "使用 Docker 部署过服务", "Docker",
                "RESUME_EXTRACTED", "PENDING");
        insertFact(resumeId, "TECH_USAGE", "熟悉 Python", "Python", "RESUME_EXTRACTED", "REJECTED");
        insertFact(resumeId, "RESPONSIBILITY", "使用 Go 开发服务", "Go", "USER_CONFIRMED", "DELETED");
        insertFact(resumeId, "RESPONSIBILITY", "AI 推断：使用 Go 开发服务", "Go",
                "AI_INFERRED", "CONFIRMED");

        Integer factsBefore = jdbc.queryForObject("SELECT COUNT(*) FROM project_fact", Integer.class);
        Integer jobRequirementsBefore = jdbc.queryForObject(
                "SELECT COUNT(*) FROM job_requirement", Integer.class);

        MvcResult result = mockMvc.perform(post("/matching/analyze")
                        .header("X-ICP-Token", TOKEN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body(resumeId, jobId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.resumeId").value(resumeId))
                .andExpect(jsonPath("$.data.jobId").value(jobId))
                .andExpect(jsonPath("$.data.items.length()").value(5))
                // 类别排序：MUST, NICE, EXPERIENCE, DOMAIN, SOFT
                .andExpect(jsonPath("$.data.items[0].skill").value("Redis"))
                .andExpect(jsonPath("$.data.items[0].status").value("MATCHED"))
                .andExpect(jsonPath("$.data.items[0].factIds.length()").value(1))
                .andExpect(jsonPath("$.data.items[0].factIds[0]").value(redisFact))
                .andExpect(jsonPath("$.data.items[0].evidenceScore").value(1.0))
                .andExpect(jsonPath("$.data.items[1].skill").value("Kafka"))
                .andExpect(jsonPath("$.data.items[1].status").value("PARTIALLY_MATCHED"))
                .andExpect(jsonPath("$.data.items[1].factIds[0]").value(kafkaFact))
                .andExpect(jsonPath("$.data.items[1].evidenceScore").value(0.5))
                .andExpect(jsonPath("$.data.items[2].skill").value("Go"))
                .andExpect(jsonPath("$.data.items[2].status").value("NOT_EVIDENCED"))
                .andExpect(jsonPath("$.data.items[2].factIds.length()").value(0))
                .andExpect(jsonPath("$.data.items[2].evidenceScore").doesNotExist())
                .andExpect(jsonPath("$.data.items[3].skill").value("Docker"))
                .andExpect(jsonPath("$.data.items[3].status").value("NEEDS_CONFIRMATION"))
                .andExpect(jsonPath("$.data.items[3].factIds[0]").value(dockerFact))
                .andExpect(jsonPath("$.data.items[3].evidenceScore").doesNotExist())
                .andExpect(jsonPath("$.data.items[4].skill").value("Python"))
                .andExpect(jsonPath("$.data.items[4].status").value("USER_CONFIRMED_GAP"))
                .andExpect(jsonPath("$.data.items[4].factIds.length()").value(0))
                .andExpect(jsonPath("$.data.items[4].evidenceScore").doesNotExist())
                .andExpect(jsonPath("$.data.summary.total").value(5))
                .andExpect(jsonPath("$.data.summary.matched").value(1))
                .andExpect(jsonPath("$.data.summary.partiallyMatched").value(1))
                .andExpect(jsonPath("$.data.summary.notEvidenced").value(1))
                .andExpect(jsonPath("$.data.summary.needsConfirmation").value(1))
                .andExpect(jsonPath("$.data.summary.userConfirmedGap").value(1))
                // TASK-075：每条要求都生成可追溯的面试重点
                .andExpect(jsonPath("$.data.focus.length()").value(5))
                .andExpect(jsonPath("$.data.focus[0].requirementId").value(redisRequirement))
                .andExpect(jsonPath("$.data.focus[0].priority").value(1))
                .andExpect(jsonPath("$.data.focus[0].priorityLevel").value("HIGH"))
                .andExpect(jsonPath("$.data.focus[0].skill").value("Redis"))
                .andExpect(jsonPath("$.data.focusNotice").doesNotExist())
                .andReturn();

        String json = result.getResponse().getContentAsString(StandardCharsets.UTF_8);
        assertThat(json).doesNotContain("不具备");

        // TASK-074：结果落库（5 条要求各一行），但不改事实/要求
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM profile_job_match", Integer.class))
                .isEqualTo(5);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM project_fact", Integer.class))
                .isEqualTo(factsBefore);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM job_requirement", Integer.class))
                .isEqualTo(jobRequirementsBefore);
        // 删除的事实不参与 Go；AI_INFERRED 也不参与（上面两个 Go 事实都不应出现）
        assertThat(json).contains("\"skill\":\"Go\"");

        // GET 读取最近一次已保存结果，与 POST 返回保持一致
        mockMvc.perform(get("/matching")
                        .param("resumeId", String.valueOf(resumeId))
                        .param("jobId", String.valueOf(jobId))
                        .header("X-ICP-Token", TOKEN))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items.length()").value(5))
                .andExpect(jsonPath("$.data.items[0].status").value("MATCHED"))
                .andExpect(jsonPath("$.data.items[1].status").value("PARTIALLY_MATCHED"))
                .andExpect(jsonPath("$.data.items[2].status").value("NOT_EVIDENCED"))
                .andExpect(jsonPath("$.data.items[3].status").value("NEEDS_CONFIRMATION"))
                .andExpect(jsonPath("$.data.items[4].status").value("USER_CONFIRMED_GAP"))
                .andExpect(jsonPath("$.data.summary.total").value(5))
                .andExpect(jsonPath("$.data.focus.length()").value(5))
                .andExpect(jsonPath("$.data.focus[0].requirementId").value(redisRequirement));
    }

    @Test
    void recomputesAfterFactEditWithoutStaleEvidence() throws Exception {
        long resumeId = insertResume();
        long jobId = createJobWithFiveRequirements();
        long kafkaFact = insertFact(resumeId, "TECH_USAGE", "熟悉 Kafka", "Kafka",
                "USER_CONFIRMED", "CONFIRMED");
        insertFact(resumeId, "TECH_USAGE", "使用 Docker 部署过服务", "Docker",
                "RESUME_EXTRACTED", "PENDING");
        insertFact(resumeId, "TECH_USAGE", "熟悉 Python", "Python", "RESUME_EXTRACTED", "REJECTED");

        mockMvc.perform(post("/matching/analyze")
                        .header("X-ICP-Token", TOKEN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body(resumeId, jobId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items[1].status").value("PARTIALLY_MATCHED"))
                .andExpect(jsonPath("$.data.items[1].factIds[0]").value(kafkaFact));

        // 用户修正事实：旧事实置 DELETED，新事实 USER_CONFIRMED
        String updatedContent = "负责 Kafka 消息队列改造，解决订单积压问题";
        mockMvc.perform(patch("/profile/resumes/facts/" + kafkaFact)
                        .header("X-ICP-Token", TOKEN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"content\":\"" + updatedContent + "\",\"category\":\"TECH_USAGE\"}"))
                .andExpect(status().isOk());
        long newKafkaFact = jdbc.queryForObject(
                "SELECT id FROM project_fact WHERE resume_id = ? AND content = ?",
                Long.class, resumeId, updatedContent);
        assertThat(newKafkaFact).isNotEqualTo(kafkaFact);
        assertThat(jdbc.queryForObject(
                "SELECT confirm_status FROM project_fact WHERE id = ?", String.class, kafkaFact))
                .isEqualTo("DELETED");

        // 重新匹配：Kafka 从部分匹配变为有证据；旧 fact_id 不再出现；行数仍为 5（全量替换）
        mockMvc.perform(post("/matching/analyze")
                        .header("X-ICP-Token", TOKEN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body(resumeId, jobId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items[1].status").value("MATCHED"))
                .andExpect(jsonPath("$.data.items[1].factIds.length()").value(1))
                .andExpect(jsonPath("$.data.items[1].factIds[0]").value(newKafkaFact))
                .andExpect(jsonPath("$.data.summary.matched").value(1))
                .andExpect(jsonPath("$.data.summary.partiallyMatched").value(0));

        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM profile_job_match", Integer.class))
                .isEqualTo(5);
        mockMvc.perform(get("/matching")
                        .param("resumeId", String.valueOf(resumeId))
                        .param("jobId", String.valueOf(jobId))
                        .header("X-ICP-Token", TOKEN))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items[1].status").value("MATCHED"))
                .andExpect(jsonPath("$.data.items[1].factIds[0]").value(newKafkaFact));
    }

    @Test
    void latestBeforeAnalyzeReturnsMatchNotReady() throws Exception {
        long resumeId = insertResume();
        long jobId = createJobWithFiveRequirements();

        mockMvc.perform(get("/matching")
                        .param("resumeId", String.valueOf(resumeId))
                        .param("jobId", String.valueOf(jobId))
                        .header("X-ICP-Token", TOKEN))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.code").value("MATCH_NOT_READY"));
    }

    @Test
    void noJdOrNoRequirementsGivesExplicitFocusNotice() throws Exception {
        long resumeId = insertResume();
        long emptyJdJob = jobService.create(new JobService.JobCommand(
                "没有 JD 的岗位", null, "", null, null, null, List.of())).job().getId();

        MvcResult emptyJdResult = mockMvc.perform(post("/matching/analyze")
                        .header("X-ICP-Token", TOKEN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body(resumeId, emptyJdJob)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items.length()").value(0))
                .andExpect(jsonPath("$.data.focus.length()").value(0))
                .andReturn();
        String emptyJdJson = emptyJdResult.getResponse().getContentAsString(StandardCharsets.UTF_8);
        assertThat(emptyJdJson).contains("当前岗位还没有 JD 原文").doesNotContain("不具备");

        long noRequirementJob = jobService.create(new JobService.JobCommand(
                "有 JD 但没有要求", null, "岗位要求：Java", null, null, null, List.of())).job().getId();
        MvcResult noRequirementResult = mockMvc.perform(post("/matching/analyze")
                        .header("X-ICP-Token", TOKEN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body(resumeId, noRequirementJob)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items.length()").value(0))
                .andExpect(jsonPath("$.data.focus.length()").value(0))
                .andReturn();
        String noRequirementJson = noRequirementResult.getResponse()
                .getContentAsString(StandardCharsets.UTF_8);
        assertThat(noRequirementJson).contains("没有可用的要求");
    }

    @Test
    void rejectedAndDeletedRequirementsAreExcluded() throws Exception {
        long resumeId = insertResume();
        JobService.JobDetail job = jobService.create(new JobService.JobCommand(
                "筛选测试", null, "", null, null, null,
                List.of(
                        new JobService.RequirementCommand("MUST", "Redis", null, null),
                        new JobService.RequirementCommand("NICE", "Kafka", null, null))));
        long jobId = job.job().getId();
        long redisRequirement = job.requirements().stream()
                .filter(requirement -> "Redis".equals(requirement.getSkill()))
                .findFirst().orElseThrow().getId();
        long kafkaRequirement = job.requirements().stream()
                .filter(requirement -> "Kafka".equals(requirement.getSkill()))
                .findFirst().orElseThrow().getId();
        jdbc.update("UPDATE job_requirement SET confirm_status = 'REJECTED' WHERE id = ?", redisRequirement);
        jdbc.update("UPDATE job_requirement SET confirm_status = 'DELETED' WHERE id = ?", kafkaRequirement);

        mockMvc.perform(post("/matching/analyze")
                        .header("X-ICP-Token", TOKEN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body(resumeId, jobId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items.length()").value(0))
                .andExpect(jsonPath("$.data.summary.total").value(0));
        // 被拒绝/删除的要求不写入匹配结果
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM profile_job_match", Integer.class)).isZero();
    }

    @Test
    void validatesInputAndReportsMissingResources() throws Exception {
        long resumeId = insertResume();
        long jobId = createJobWithFiveRequirements();

        mockMvc.perform(post("/matching/analyze")
                        .header("X-ICP-Token", TOKEN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("COMMON_VALIDATION_FAILED"));

        mockMvc.perform(get("/matching").header("X-ICP-Token", TOKEN))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("COMMON_VALIDATION_FAILED"));

        mockMvc.perform(get("/matching")
                        .param("resumeId", "999999")
                        .param("jobId", String.valueOf(jobId))
                        .header("X-ICP-Token", TOKEN))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.code").value("PROFILE_RESUME_NOT_FOUND"));

        mockMvc.perform(post("/matching/analyze")
                        .header("X-ICP-Token", TOKEN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body(999_999L, jobId)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.code").value("PROFILE_RESUME_NOT_FOUND"));

        mockMvc.perform(post("/matching/analyze")
                        .header("X-ICP-Token", TOKEN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body(resumeId, 999_999L)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.code").value("JOB_NOT_FOUND"));
    }

    @Test
    void analyzeRequiresToken() throws Exception {
        long resumeId = insertResume();
        long jobId = createJobWithFiveRequirements();

        mockMvc.perform(post("/matching/analyze")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body(resumeId, jobId)))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error.code").value("SECURITY_UNAUTHORIZED"));
    }
}
