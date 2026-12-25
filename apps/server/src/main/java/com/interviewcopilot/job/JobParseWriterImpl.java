package com.interviewcopilot.job;

import java.util.HashMap;
import java.util.Map;

import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import com.interviewcopilot.job.JobParsePayloadValidator.Payload;
import com.interviewcopilot.job.JobParsePayloadValidator.Requirement;

/**
 * JD 解析结果写入器（TASK-071）。
 *
 * <p>关键约束：
 * <ol>
 *   <li>**只替换待确认要求**：`confirm_status='PENDING'` 的行会被删除后重建；
 *       用户已确认/已拒绝的要求保留，重解析不丢用户决定；</li>
 *   <li>新要求一律 `PENDING`，不自动确认；</li>
 *   <li>不触碰 `resume_*`/`project_*`/`user_profile` 等个人资料表；</li>
 *   <li>失败只更新 `parse_status='FAILED'`，不写入半成品要求。</li>
 * </ol>
 */
@Component
class JobParseWriterImpl implements JobParseService.ResultWriter {

    private final JobMapper mapper;

    JobParseWriterImpl(JobMapper mapper) {
        this.mapper = mapper;
    }

    @Override
    @Transactional
    public void replace(long jobId, Payload payload) {
        // 1) 只清理尚未被用户确认/拒绝的旧解析结果
        mapper.deletePendingRequirements(jobId);

        // 2) 写入新要求（默认 PENDING）
        int sort = 0;
        for (Requirement requirement : payload.requirements()) {
            Map<String, Object> row = new HashMap<>();
            row.put("jobId", jobId);
            row.put("category", requirement.category());
            row.put("skill", requirement.skill());
            row.put("level", requirement.level());
            row.put("evidenceHint", requirement.evidenceHint());
            row.put("sortOrder", sort++);
            mapper.insertRequirement(row);
        }

        // 3) 回填可选的岗位元信息（null 保留原值），并标记解析成功
        mapper.updateJob(jobId, null, null, null,
                payload.seniority(), payload.yearsRequired(), payload.domain());
        mapper.updateParseStatus(jobId, JobParseService.STATUS_PARSED);
    }

    @Override
    @Transactional
    public void markParseFailed(long jobId, String reason) {
        mapper.updateParseStatus(jobId, JobParseService.STATUS_FAILED);
    }
}
