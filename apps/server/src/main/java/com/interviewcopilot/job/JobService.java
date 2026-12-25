package com.interviewcopilot.job;

import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.interviewcopilot.common.error.BusinessException;
import com.interviewcopilot.common.error.ErrorCode;

/**
 * 岗位档案与岗位要求管理（TASK-070）。
 *
 * <p>范围边界：
 * <ul>
 *   <li>本类负责**手工录入/编辑**的 CRUD 与"必备/加分分列"；</li>
 *   <li>JD 智能解析由 {@link JobParseService}（TASK-071）负责，解析成功后将 `parse_status`
 *       置为 `PARSED`；新建岗位仍为 `PENDING`；</li>
 *   <li>**不做**匹配、不读写个人资料表（`resume_*`/`project_fact`）。</li>
 * </ul>
 *
 * <p>设计约束（ADR-021 §2.1）：
 * <ul>
 *   <li>`category ∈ {MUST, NICE, EXPERIENCE, DOMAIN, SOFT}`，必备与加分在**存储层**分离，
 *       不接受"未分类"的要求——分类缺失即拒绝，避免后续把加分当必备；</li>
 *   <li>新建要求一律 `confirm_status=PENDING`：AI 或用户录入的内容都要经过确认流程
 *       （TASK-072 的 UI 才会有确认动作，本任务先把状态字段与过滤接口立好）。</li>
 * </ul>
 */
@Service
public class JobService {

    /** 允许的要求类别（与 V3 `job_requirement.category` 的 CHECK 一致）。 */
    public static final List<String> CATEGORIES =
            List.of("MUST", "NICE", "EXPERIENCE", "DOMAIN", "SOFT");

    /** 职级取值（可空）。 */
    static final List<String> SENIORITY = List.of("JUNIOR", "MID", "SENIOR", "LEAD");

    private static final int MAX_TEXT = 200;
    private static final int MAX_RAW_TEXT = 100_000;

    private final JobMapper mapper;

    public JobService(JobMapper mapper) {
        this.mapper = mapper;
    }

    // ---------- 岗位档案 ----------

    /** 列表（含要求数量，按当前使用优先排序）。 */
    public List<JobMapper.JobRow> list() {
        return mapper.listAll();
    }

    /** 详情（含要求列表）。 */
    public JobDetail get(long id) {
        JobMapper.JobRow job = requireJob(id);
        return new JobDetail(job, mapper.listRequirements(id));
    }

    /**
     * 新建岗位档案。
     *
     * <p>`parse_status` 固定为 `PENDING`：本任务不解析 JD，解析属 TASK-071。
     */
    @Transactional
    public JobDetail create(JobCommand command) {
        String title = requireText(command.title(), "岗位名称", 120);
        String rawText = command.rawText() == null ? "" : command.rawText().trim();
        if (rawText.length() > MAX_RAW_TEXT) {
            throw new BusinessException(ErrorCode.COMMON_VALIDATION_FAILED, "岗位描述过长（上限 100000 字）");
        }
        String seniority = normalizeSeniority(command.seniority());

        JobMapper.InsertJobRow row = new JobMapper.InsertJobRow(
                title,
                trimToNull(command.company(), 120),
                rawText,
                seniority,
                command.yearsRequired(),
                trimToNull(command.domain(), 120),
                // 第一份岗位自动成为"当前目标岗位"
                mapper.countAll() == 0 ? 1 : 0);
        mapper.insertJob(row);
        long jobId = row.getId() == null ? 0L : row.getId();

        if (command.requirements() != null) {
            int sort = 0;
            for (RequirementCommand requirement : command.requirements()) {
                insertRequirement(jobId, requirement, sort++);
            }
        }
        return get(jobId);
    }

    /** 更新岗位档案（只更新传入的非 null 字段）。 */
    @Transactional
    public JobDetail update(long id, JobCommand command) {
        requireJob(id);
        String title = command.title() == null ? null : requireText(command.title(), "岗位名称", 120);
        String seniority = command.seniority() == null ? null : normalizeSeniority(command.seniority());
        String rawText = command.rawText();
        if (rawText != null && rawText.length() > MAX_RAW_TEXT) {
            throw new BusinessException(ErrorCode.COMMON_VALIDATION_FAILED, "岗位描述过长（上限 100000 字）");
        }
        mapper.updateJob(
                id,
                title,
                trimToNull(command.company(), 120),
                rawText == null ? null : rawText.trim(),
                seniority,
                command.yearsRequired(),
                trimToNull(command.domain(), 120));
        return get(id);
    }

    /** 删除岗位（要求由外键 ON DELETE CASCADE 一并删除）。 */
    @Transactional
    public void delete(long id) {
        requireJob(id);
        mapper.deleteJob(id);
    }

    /** 设为当前目标岗位（保证同一时刻只有一个）。 */
    @Transactional
    public JobDetail activate(long id) {
        requireJob(id);
        mapper.deactivateAll();
        mapper.activate(id);
        return get(id);
    }

    // ---------- 岗位要求 ----------

    @Transactional
    public JobMapper.RequirementRow addRequirement(long jobId, RequirementCommand command) {
        requireJob(jobId);
        int sort = mapper.maxSortOrder(jobId) + 1;
        long id = insertRequirement(jobId, command, sort);
        return mapper.findRequirement(id);
    }

    /** 更新要求（可改类别、内容、等级、证据提示）。 */
    @Transactional
    public JobMapper.RequirementRow updateRequirement(long requirementId, RequirementCommand command) {
        JobMapper.RequirementRow existing = requireRequirement(requirementId);
        String category = command.category() == null
                ? existing.getCategory()
                : normalizeCategory(command.category());
        String skill = command.skill() == null
                ? existing.getSkill()
                : requireText(command.skill(), "技能/要求", MAX_TEXT);
        mapper.updateRequirement(
                requirementId,
                category,
                skill,
                trimToNull(command.level(), 60),
                trimToNull(command.evidenceHint(), 500));
        return mapper.findRequirement(requirementId);
    }

    /** 确认或拒绝一条要求（PENDING → CONFIRMED/REJECTED）。 */
    @Transactional
    public JobMapper.RequirementRow setRequirementStatus(long requirementId, String status) {
        JobMapper.RequirementRow existing = requireRequirement(requirementId);
        String target = status == null ? "" : status.toUpperCase();
        if (!"CONFIRMED".equals(target) && !"REJECTED".equals(target)) {
            throw new BusinessException(ErrorCode.COMMON_VALIDATION_FAILED,
                    "状态只能是 CONFIRMED 或 REJECTED");
        }
        mapper.setRequirementStatus(requirementId, target);
        return mapper.findRequirement(existing.getId());
    }

    @Transactional
    public void deleteRequirement(long requirementId) {
        requireRequirement(requirementId);
        mapper.deleteRequirement(requirementId);
    }

    // ---------- 内部 ----------

    private long insertRequirement(long jobId, RequirementCommand command, int sort) {
        String category = normalizeCategory(command.category());
        String skill = requireText(command.skill(), "技能/要求", MAX_TEXT);
        java.util.Map<String, Object> row = new java.util.HashMap<>();
        row.put("jobId", jobId);
        row.put("category", category);
        row.put("skill", skill);
        row.put("level", trimToNull(command.level(), 60));
        row.put("evidenceHint", trimToNull(command.evidenceHint(), 500));
        row.put("sortOrder", sort);
        mapper.insertRequirement(row);
        Object generated = row.get("id");
        return generated instanceof Number number ? number.longValue() : 0L;
    }

    private JobMapper.JobRow requireJob(long id) {
        JobMapper.JobRow job = mapper.findJob(id);
        if (job == null) {
            throw new BusinessException(ErrorCode.JOB_NOT_FOUND, "岗位不存在或已被删除");
        }
        return job;
    }

    private JobMapper.RequirementRow requireRequirement(long id) {
        JobMapper.RequirementRow requirement = mapper.findRequirement(id);
        if (requirement == null) {
            throw new BusinessException(ErrorCode.COMMON_NOT_FOUND, "该要求不存在或已被删除");
        }
        return requirement;
    }

    private static String normalizeCategory(String raw) {
        String value = raw == null ? "" : raw.trim().toUpperCase();
        if (!CATEGORIES.contains(value)) {
            throw new BusinessException(ErrorCode.COMMON_VALIDATION_FAILED,
                    "要求类别必须是 MUST、NICE、EXPERIENCE、DOMAIN 或 SOFT");
        }
        return value;
    }

    private static String normalizeSeniority(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String value = raw.trim().toUpperCase();
        if (!SENIORITY.contains(value)) {
            throw new BusinessException(ErrorCode.COMMON_VALIDATION_FAILED,
                    "职级必须是 JUNIOR、MID、SENIOR 或 LEAD");
        }
        return value;
    }

    private static String requireText(String raw, String label, int max) {
        String value = raw == null ? "" : raw.trim();
        if (value.isEmpty()) {
            throw new BusinessException(ErrorCode.COMMON_VALIDATION_FAILED, label + "不能为空");
        }
        if (value.length() > max) {
            throw new BusinessException(ErrorCode.COMMON_VALIDATION_FAILED,
                    label + "过长（上限 " + max + " 字）");
        }
        return value;
    }

    private static String trimToNull(String raw, int max) {
        if (raw == null) {
            return null;
        }
        String value = raw.trim();
        if (value.isEmpty()) {
            return null;
        }
        return value.length() > max ? value.substring(0, max) : value;
    }

    /** 岗位详情。 */
    public record JobDetail(JobMapper.JobRow job, List<JobMapper.RequirementRow> requirements) {
    }

    /** 新建/更新岗位的入参。 */
    public record JobCommand(
            String title,
            String company,
            String rawText,
            String seniority,
            Double yearsRequired,
            String domain,
            List<RequirementCommand> requirements) {
    }

    /** 要求的入参。 */
    public record RequirementCommand(
            String category,
            String skill,
            String level,
            String evidenceHint) {
    }
}
