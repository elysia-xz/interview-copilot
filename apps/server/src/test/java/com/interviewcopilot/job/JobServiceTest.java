package com.interviewcopilot.job;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import com.interviewcopilot.common.error.BusinessException;

/**
 * IT-JOB-001：岗位档案与要求管理（TASK-070）。
 *
 * <p>覆盖：CRUD、必备/加分分列、当前岗位互斥、删除级联、确认状态、类别校验。
 * **不含** JD 解析（TASK-071）、**不触碰**任何 `resume_*`/`project_fact` 表。
 */
@SpringBootTest
class JobServiceTest {

    @Autowired
    private JobService service;

    @Autowired
    private JdbcTemplate jdbc;

    @BeforeEach
    void clean() {
        jdbc.update("DELETE FROM job_requirement");
        jdbc.update("DELETE FROM job_profile");
    }

    private JobService.JobCommand command(String title, List<JobService.RequirementCommand> requirements) {
        return new JobService.JobCommand(title, "某公司", "岗位职责：负责后端开发", "MID", 3.0, "电商", requirements);
    }

    @Test
    void createsJobAndFirstOneBecomesActive() {
        var created = service.create(command("Java 后端", List.of()));

        assertThat(created.job().getTitle()).isEqualTo("Java 后端");
        assertThat(created.job().isActive()).isTrue();
        // 本任务不解析 JD
        assertThat(created.job().getParseStatus()).isEqualTo("PENDING");
        assertThat(service.list()).hasSize(1);
    }

    @Test
    void keepsMustAndNiceSeparate() {
        var created = service.create(command("Java 后端", List.of(
                new JobService.RequirementCommand("MUST", "Java 基础", "熟练", null),
                new JobService.RequirementCommand("MUST", "MySQL", null, null),
                new JobService.RequirementCommand("NICE", "Kafka", null, null))));

        var requirements = created.requirements();
        assertThat(requirements).hasSize(3);
        // 排序：MUST 在前
        assertThat(requirements.get(0).getCategory()).isEqualTo("MUST");
        assertThat(requirements.get(1).getCategory()).isEqualTo("MUST");
        assertThat(requirements.get(2).getCategory()).isEqualTo("NICE");
        // 新增一律待确认
        assertThat(requirements).allMatch(r -> "PENDING".equals(r.getConfirmStatus()));
    }

    @Test
    void rejectsUnknownCategoryAndEmptySkill() {
        var job = service.create(command("Java", List.of()));

        assertThatThrownBy(() -> service.addRequirement(job.job().getId(),
                new JobService.RequirementCommand("MUST_HAVE", "Java", null, null)))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("类别");

        assertThatThrownBy(() -> service.addRequirement(job.job().getId(),
                new JobService.RequirementCommand("MUST", "   ", null, null)))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("不能为空");
    }

    @Test
    void rejectsBlankTitleAndIllegalSeniority() {
        assertThatThrownBy(() -> service.create(command("  ", List.of())))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("岗位名称");

        assertThatThrownBy(() -> service.create(new JobService.JobCommand(
                "Java", null, "", "EXPERT", null, null, null)))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("职级");
    }

    @Test
    void activatingSecondJobDeactivatesFirst() {
        var first = service.create(command("岗位A", List.of()));
        var second = service.create(command("岗位B", List.of()));

        service.activate(second.job().getId());

        Integer actives = jdbc.queryForObject(
                "SELECT COUNT(*) FROM job_profile WHERE is_active = 1", Integer.class);
        assertThat(actives).isEqualTo(1);
        assertThat(service.get(second.job().getId()).job().isActive()).isTrue();
        assertThat(service.get(first.job().getId()).job().isActive()).isFalse();
    }

    @Test
    void updatesJobFieldsAndKeepsUntouchedOnes() {
        var created = service.create(command("原名称", List.of()));

        service.update(created.job().getId(), new JobService.JobCommand(
                "新名称", null, null, "SENIOR", null, null, null));

        var updated = service.get(created.job().getId()).job();
        assertThat(updated.getTitle()).isEqualTo("新名称");
        assertThat(updated.getSeniority()).isEqualTo("SENIOR");
        // 未传的字段保持原值（COALESCE 语义）
        assertThat(updated.getCompany()).isEqualTo("某公司");
        assertThat(updated.getDomain()).isEqualTo("电商");
    }

    @Test
    void updateRequirementChangesCategoryAndContent() {
        var job = service.create(command("Java", List.of()));
        var added = service.addRequirement(job.job().getId(),
                new JobService.RequirementCommand("NICE", "Kafka", null, null));

        var updated = service.updateRequirement(added.getId(), new JobService.RequirementCommand(
                "MUST", "Kafka 与消息队列", "精通", "能说明削峰与顺序性"));

        assertThat(updated.getCategory()).isEqualTo("MUST");
        assertThat(updated.getSkill()).isEqualTo("Kafka 与消息队列");
        assertThat(updated.getEvidenceHint()).contains("削峰");
    }

    @Test
    void confirmsOrRejectsRequirement() {
        var job = service.create(command("Java", List.of()));
        var added = service.addRequirement(job.job().getId(),
                new JobService.RequirementCommand("MUST", "Redis", null, null));

        assertThat(service.setRequirementStatus(added.getId(), "confirmed").getConfirmStatus())
                .isEqualTo("CONFIRMED");

        assertThatThrownBy(() -> service.setRequirementStatus(added.getId(), "PENDING"))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("CONFIRMED");
    }

    @Test
    void deletesRequirementAndJobCascades() {
        var job = service.create(command("Java", List.of(
                new JobService.RequirementCommand("MUST", "Java", null, null))));
        long jobId = job.job().getId();
        long requirementId = job.requirements().get(0).getId();

        service.deleteRequirement(requirementId);
        assertThat(service.get(jobId).requirements()).isEmpty();

        service.addRequirement(jobId, new JobService.RequirementCommand("MUST", "MySQL", null, null));
        service.delete(jobId);

        // 级联：job 删除后要求不再存在
        Integer remaining = jdbc.queryForObject(
                "SELECT COUNT(*) FROM job_requirement WHERE job_id = ?", Integer.class, jobId);
        assertThat(remaining).isZero();
        assertThatThrownBy(() -> service.get(jobId))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("岗位不存在");
    }

    /** 负向断言：岗位管理不得写入个人资料表（TASK-071 的边界在本任务就锁死）。 */
    @Test
    void jobOperationsNeverTouchProfileTables() {
        Integer resumesBefore = jdbc.queryForObject("SELECT COUNT(*) FROM resume_document", Integer.class);
        Integer factsBefore = jdbc.queryForObject("SELECT COUNT(*) FROM project_fact", Integer.class);

        var job = service.create(command("Java", List.of(
                new JobService.RequirementCommand("MUST", "Redis", null, null))));
        service.activate(job.job().getId());
        service.updateRequirement(job.requirements().get(0).getId(),
                new JobService.RequirementCommand("MUST", "Redis 缓存", null, null));

        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM resume_document", Integer.class))
                .isEqualTo(resumesBefore);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM project_fact", Integer.class))
                .isEqualTo(factsBefore);
    }
}
