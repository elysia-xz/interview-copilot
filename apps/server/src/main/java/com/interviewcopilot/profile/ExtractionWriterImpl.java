package com.interviewcopilot.profile;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Component;

import com.interviewcopilot.profile.ResumeParsePayloadValidator.Fact;
import com.interviewcopilot.profile.ResumeParsePayloadValidator.Payload;
import com.interviewcopilot.profile.ResumeParsePayloadValidator.Project;
import com.interviewcopilot.profile.ResumeParsePayloadValidator.Work;

/**
 * 抽取结果写入器（TASK-067）。
 *
 * <p>关键约束：
 * <ol>
 *   <li>**只清理抽取产物**：`source_type='RESUME_EXTRACTED'` 或 `confirm_status='PENDING'`；
 *       用户已确认（`USER_CONFIRMED`）或主动补充（`USER_ADDED`）的记录永不删除；</li>
 *   <li>重写时先删后插，保证"重复抽取不产生重复事实"；</li>
 *   <li>每条事实写一条 `project_fact_source`（`RESUME_EXCERPT` + 原文片段），保证可追溯；</li>
 *   <li>事实默认 `PENDING`，不自动确认（未经用户确认不得成为已确认事实）。</li>
 * </ol>
 */
@Component
class ExtractionWriterImpl implements ResumeParseService.ExtractionWriter {

    private final ProfileWriteMapper mapper;

    ExtractionWriterImpl(ProfileWriteMapper mapper) {
        this.mapper = mapper;
    }

    @Override
    @org.springframework.transaction.annotation.Transactional
    public boolean replaceExtraction(long resumeId, Payload payload) {
        int previous = mapper.countExtractedArtifacts(resumeId);
        // 1) 只删除抽取产物（用户确认/用户补充的内容保留）
        mapper.deleteExtractedFacts(resumeId);
        mapper.deleteExtractedProjects(resumeId);
        mapper.deleteExtractedWorks(resumeId);

        // 2) 工作经历
        for (Work work : payload.works()) {
            Map<String, Object> row = new HashMap<>();
            row.put("resumeId", resumeId);
            row.put("company", work.company());
            row.put("position", work.position());
            row.put("startDate", work.period());
            row.put("description", work.summary());
            mapper.insertWork(row);
        }

        // 3) 项目经历（先建项目，事实才能引用 project_id）
        Map<String, Long> projectIds = new HashMap<>();
        for (Project project : payload.projects()) {
            Map<String, Object> row = new HashMap<>();
            row.put("resumeId", resumeId);
            row.put("name", project.name());
            row.put("role", project.role());
            row.put("period", project.period());
            row.put("techStack", String.join(",", project.techStack()));
            row.put("description", project.summary());
            mapper.insertProject(row);
            Object generated = row.get("id");
            if (generated instanceof Number number) {
                projectIds.put(project.name(), number.longValue());
            }
        }

        // 4) 事实 + 来源
        for (Fact fact : payload.facts()) {
            Long projectId = fact.projectName() == null ? null : projectIds.get(fact.projectName());
            Map<String, Object> row = new HashMap<>();
            row.put("resumeId", resumeId);
            row.put("projectId", projectId);
            row.put("category", fact.category());
            row.put("content", fact.content());
            row.put("techTerms", String.join(",", fact.techTerms()));
            row.put("sourceType", ResumeParseService.SOURCE_RESUME_EXTRACTED);
            row.put("confirmStatus", ResumeParseService.STATUS_PENDING);
            mapper.insertFact(row);
            Object generated = row.get("id");
            if (generated instanceof Number number) {
                Map<String, Object> source = new HashMap<>();
                source.put("factId", number.longValue());
                source.put("sourceKind", "RESUME_EXCERPT");
                source.put("sourceRef", "resume:" + resumeId);
                source.put("excerpt", fact.excerpt());
                mapper.insertFactSource(source);
            }
        }

        mapper.markParsed(resumeId);
        return previous > 0;
    }

    @Override
    public void markParseFailed(long resumeId, String reason) {
        // 只保留简短原因，避免把模型输出写进库（可能含简历内容）
        String trimmed = reason == null ? "解析失败" : reason;
        mapper.markParseFailed(resumeId, trimmed.length() > 200 ? trimmed.substring(0, 200) : trimmed);
    }

    /** 供测试断言：抽取产物条数。 */
    int countExtracted(long resumeId) {
        return mapper.countExtractedArtifacts(resumeId);
    }

    /** 供测试断言：该简历的工作/项目条数。 */
    Map<String, Integer> counts(long resumeId) {
        return Map.of(
                "works", mapper.countWorks(resumeId),
                "projects", mapper.countProjects(resumeId),
                "facts", mapper.countExtractedArtifacts(resumeId));
    }

    /** 供测试断言：来源条数。 */
    int sourceCount(long resumeId) {
        return mapper.countFactSources(resumeId);
    }

    List<String> factContents(long resumeId) {
        return mapper.listFactContents(resumeId);
    }
}
