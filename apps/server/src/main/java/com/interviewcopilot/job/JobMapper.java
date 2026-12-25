package com.interviewcopilot.job;

import java.util.List;

import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

/**
 * 岗位档案与要求的读写（TASK-070）。
 *
 * <p>查询全部使用固定 SQL：注解 SQL 里的动态 `<script>` 若不以 `<script>` 开头
 * 会被当作普通 SQL（曾导致 `near "test": syntax error`，见 D-136）。
 */
@Mapper
public interface JobMapper {

    /**
     * 岗位行（含要求数量）。
     *
     * <p>用**可变 POJO 而非 record**：MyBatis 的构造器自动映射要求参数名可用
     * （需 `-parameters`），当前构建未开启，record 会抛
     * `Constructor auto-mapping ... failed`。与仓库内其它实体（AiProvider/ResumeDocument）保持一致。
     */
    class JobRow {
        private long id;
        private String title;
        private String company;
        private String rawText;
        private String seniority;
        private Double yearsRequired;
        private String domain;
        private boolean active;
        private String parseStatus;
        private String createdAt;
        private String updatedAt;
        private int requirementCount;

        public long getId() { return id; }
        public void setId(long id) { this.id = id; }
        public String getTitle() { return title; }
        public void setTitle(String title) { this.title = title; }
        public String getCompany() { return company; }
        public void setCompany(String company) { this.company = company; }
        public String getRawText() { return rawText; }
        public void setRawText(String rawText) { this.rawText = rawText; }
        public String getSeniority() { return seniority; }
        public void setSeniority(String seniority) { this.seniority = seniority; }
        public Double getYearsRequired() { return yearsRequired; }
        public void setYearsRequired(Double yearsRequired) { this.yearsRequired = yearsRequired; }
        public String getDomain() { return domain; }
        public void setDomain(String domain) { this.domain = domain; }
        public boolean isActive() { return active; }
        public void setActive(boolean active) { this.active = active; }
        public String getParseStatus() { return parseStatus; }
        public void setParseStatus(String parseStatus) { this.parseStatus = parseStatus; }
        public String getCreatedAt() { return createdAt; }
        public void setCreatedAt(String createdAt) { this.createdAt = createdAt; }
        public String getUpdatedAt() { return updatedAt; }
        public void setUpdatedAt(String updatedAt) { this.updatedAt = updatedAt; }
        public int getRequirementCount() { return requirementCount; }
        public void setRequirementCount(int requirementCount) { this.requirementCount = requirementCount; }
    }

    /** 要求行。 */
    class RequirementRow {
        private long id;
        private long jobId;
        private String category;
        private String skill;
        private String level;
        private String evidenceHint;
        private String confirmStatus;
        private int sortOrder;

        public long getId() { return id; }
        public void setId(long id) { this.id = id; }
        public long getJobId() { return jobId; }
        public void setJobId(long jobId) { this.jobId = jobId; }
        public String getCategory() { return category; }
        public void setCategory(String category) { this.category = category; }
        public String getSkill() { return skill; }
        public void setSkill(String skill) { this.skill = skill; }
        public String getLevel() { return level; }
        public void setLevel(String level) { this.level = level; }
        public String getEvidenceHint() { return evidenceHint; }
        public void setEvidenceHint(String evidenceHint) { this.evidenceHint = evidenceHint; }
        public String getConfirmStatus() { return confirmStatus; }
        public void setConfirmStatus(String confirmStatus) { this.confirmStatus = confirmStatus; }
        public int getSortOrder() { return sortOrder; }
        public void setSortOrder(int sortOrder) { this.sortOrder = sortOrder; }
    }
    /** 插入参数（需要回填自增 id）。 */
    class InsertJobRow {
        private Long id;
        private final String title;
        private final String company;
        private final String rawText;
        private final String seniority;
        private final Double yearsRequired;
        private final String domain;
        private final Integer isActive;

        public InsertJobRow(String title, String company, String rawText, String seniority,
                            Double yearsRequired, String domain, Integer isActive) {
            this.title = title;
            this.company = company;
            this.rawText = rawText;
            this.seniority = seniority;
            this.yearsRequired = yearsRequired;
            this.domain = domain;
            this.isActive = isActive;
        }

        public Long getId() {
            return id;
        }

        public void setId(Long id) {
            this.id = id;
        }

        public String getTitle() {
            return title;
        }

        public String getCompany() {
            return company;
        }

        public String getRawText() {
            return rawText;
        }

        public String getSeniority() {
            return seniority;
        }

        public Double getYearsRequired() {
            return yearsRequired;
        }

        public String getDomain() {
            return domain;
        }

        public Integer getIsActive() {
            return isActive;
        }
    }

    // ---------- job_profile ----------

    @Select("""
            SELECT j.id, j.title, j.company, j.raw_text, j.seniority, j.years_required, j.domain,
                   j.is_active AS active, j.parse_status, j.created_at, j.updated_at,
                   (SELECT COUNT(*) FROM job_requirement r
                     WHERE r.job_id = j.id AND r.confirm_status <> 'DELETED') AS requirement_count
            FROM job_profile j
            ORDER BY j.is_active DESC, j.updated_at DESC, j.id DESC
            """)
    List<JobRow> listAll();

    @Select("""
            SELECT j.id, j.title, j.company, j.raw_text, j.seniority, j.years_required, j.domain,
                   j.is_active AS active, j.parse_status, j.created_at, j.updated_at,
                   (SELECT COUNT(*) FROM job_requirement r
                     WHERE r.job_id = j.id AND r.confirm_status <> 'DELETED') AS requirement_count
            FROM job_profile j WHERE j.id = #{id}
            """)
    JobRow findJob(@Param("id") long id);

    @Select("SELECT COUNT(*) FROM job_profile")
    int countAll();

    @Insert("""
            INSERT INTO job_profile
                (title, company, raw_text, seniority, years_required, domain, is_active, parse_status)
            VALUES
                (#{title}, #{company}, #{rawText}, #{seniority}, #{yearsRequired}, #{domain},
                 COALESCE(#{isActive}, 0), 'PENDING')
            """)
    @Options(useGeneratedKeys = true, keyProperty = "id", keyColumn = "id")
    int insertJob(InsertJobRow row);

    @Update("""
            UPDATE job_profile
            SET title = COALESCE(#{title}, title),
                company = COALESCE(#{company}, company),
                raw_text = COALESCE(#{rawText}, raw_text),
                seniority = COALESCE(#{seniority}, seniority),
                years_required = COALESCE(#{yearsRequired}, years_required),
                domain = COALESCE(#{domain}, domain),
                updated_at = strftime('%Y-%m-%dT%H:%M:%fZ','now')
            WHERE id = #{id}
            """)
    int updateJob(@Param("id") long id,
                  @Param("title") String title,
                  @Param("company") String company,
                  @Param("rawText") String rawText,
                  @Param("seniority") String seniority,
                  @Param("yearsRequired") Double yearsRequired,
                  @Param("domain") String domain);

    /** 更新 JD 解析状态（PENDING/PARSED/FAILED）。 */
    @Update("""
            UPDATE job_profile
            SET parse_status = #{status},
                updated_at = strftime('%Y-%m-%dT%H:%M:%fZ','now')
            WHERE id = #{id}
            """)
    int updateParseStatus(@Param("id") long id, @Param("status") String status);

    @Delete("DELETE FROM job_profile WHERE id = #{id}")
    int deleteJob(@Param("id") long id);

    @Update("UPDATE job_profile SET is_active = 0 WHERE is_active = 1")
    int deactivateAll();

    @Update("""
            UPDATE job_profile
            SET is_active = 1, updated_at = strftime('%Y-%m-%dT%H:%M:%fZ','now')
            WHERE id = #{id}
            """)
    int activate(@Param("id") long id);

    // ---------- job_requirement ----------

    @Select("""
            SELECT id, job_id, category, skill, level, evidence_hint, confirm_status, sort_order
            FROM job_requirement
            WHERE job_id = #{jobId} AND confirm_status <> 'DELETED'
            ORDER BY CASE category
                       WHEN 'MUST' THEN 0 WHEN 'NICE' THEN 1 WHEN 'EXPERIENCE' THEN 2
                       WHEN 'DOMAIN' THEN 3 ELSE 4 END,
                     sort_order, id
            """)
    List<RequirementRow> listRequirements(@Param("jobId") long jobId);

    @Select("""
            SELECT id, job_id, category, skill, level, evidence_hint, confirm_status, sort_order
            FROM job_requirement WHERE id = #{id}
            """)
    RequirementRow findRequirement(@Param("id") long id);

    @Select("SELECT COALESCE(MAX(sort_order), -1) FROM job_requirement WHERE job_id = #{jobId}")
    int maxSortOrder(@Param("jobId") long jobId);

    /**
     * 插入要求并用 Map 回填自增 id。
     *
     * <p>为什么用 Map：MyBatis 的 `useGeneratedKeys` 需要把主键写回**参数对象**，
     * 多参数签名没有可写回的载体（事实写入用的是同一套做法）。
     */
    @Insert("""
            INSERT INTO job_requirement
                (job_id, category, skill, level, evidence_hint, confirm_status, sort_order)
            VALUES
                (#{jobId}, #{category}, #{skill}, #{level}, #{evidenceHint}, 'PENDING', #{sortOrder})
            """)
    @Options(useGeneratedKeys = true, keyProperty = "id", keyColumn = "id")
    int insertRequirement(java.util.Map<String, Object> row);

    @Update("""
            UPDATE job_requirement
            SET category = #{category}, skill = #{skill},
                level = #{level}, evidence_hint = #{evidenceHint}
            WHERE id = #{id}
            """)
    int updateRequirement(@Param("id") long id,
                          @Param("category") String category,
                          @Param("skill") String skill,
                          @Param("level") String level,
                          @Param("evidenceHint") String evidenceHint);

    @Update("UPDATE job_requirement SET confirm_status = #{status} WHERE id = #{id}")
    int setRequirementStatus(@Param("id") long id, @Param("status") String status);

    @Delete("DELETE FROM job_requirement WHERE id = #{id}")
    int deleteRequirement(@Param("id") long id);

    /** 删除岗位下尚未确认/拒绝的要求（JD 重解析前清理旧解析结果）。 */
    @Delete("DELETE FROM job_requirement WHERE job_id = #{jobId} AND confirm_status = 'PENDING'")
    int deletePendingRequirements(@Param("jobId") long jobId);
}
