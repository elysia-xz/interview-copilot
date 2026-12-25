package com.interviewcopilot.matching;

import java.util.List;

import org.springframework.stereotype.Service;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.interviewcopilot.common.error.BusinessException;
import com.interviewcopilot.common.error.ErrorCode;
import com.interviewcopilot.job.JobMapper;
import com.interviewcopilot.job.JobService;
import com.interviewcopilot.profile.ResumeDocumentService;

/**
 * 匹配分析编排（TASK-073 / TASK-074）。
 *
 * <p>`analyze` 读取简历事实与岗位要求，调用 {@link MatchingEngine} 计算五状态，
 * 再把结果写入 `profile_job_match`（按 resumeId+jobId 全量替换）；`latest` 读取最近一次
 * 已保存结果。读取使用固定 SQL，不读取简历/JD 全文进 Prompt，也不触发任何 AI 调用。
 */
@Service
public class MatchingService {

    private final ResumeDocumentService resumeService;
    private final JobService jobService;
    private final MatchingFactMapper factMapper;
    private final MatchingMatchMapper matchMapper;
    private final MatchingEngine engine;
    private final MatchResultWriter writer;
    private final InterviewFocusService focusService;
    private final ObjectMapper objectMapper;

    public MatchingService(
            ResumeDocumentService resumeService,
            JobService jobService,
            MatchingFactMapper factMapper,
            MatchingMatchMapper matchMapper,
            MatchingEngine engine,
            MatchResultWriter writer,
            InterviewFocusService focusService,
            ObjectMapper objectMapper) {
        this.resumeService = resumeService;
        this.jobService = jobService;
        this.factMapper = factMapper;
        this.matchMapper = matchMapper;
        this.engine = engine;
        this.writer = writer;
        this.focusService = focusService;
        this.objectMapper = objectMapper;
    }

    /** 计算并持久化一次匹配分析。 */
    public MatchAnalysis analyze(long resumeId, long jobId) {
        MatchAnalysis analysis = preview(resumeId, jobId);
        // 写事务只包住持久化步骤（Hikari 单连接，ADR-009），读与算法均在事务外
        writer.replace(resumeId, jobId, analysis.items());
        return analysis;
    }

    /**
     * 只计算不持久化的匹配分析（TASK-082 面试计划生成复用）。
     *
     * <p>不写 `profile_job_match`，避免“生成面试计划”产生匹配持久化副作用。
     */
    public MatchAnalysis preview(long resumeId, long jobId) {
        // 先校验两侧资源存在，错误语义沿用 PROFILE_RESUME_NOT_FOUND / JOB_NOT_FOUND
        resumeService.require(resumeId);
        JobService.JobDetail job = jobService.get(jobId);

        List<MatchingEngine.RequirementInput> requirements = job.requirements().stream()
                // 被用户拒绝的要求不是"岗位要什么"；DELETED 已由查询排除
                .filter(this::isActiveRequirement)
                .map(this::toRequirementInput)
                .toList();

        List<MatchingEngine.FactInput> facts = factMapper.listSignals(resumeId).stream()
                .map(signal -> new MatchingEngine.FactInput(
                        signal.id(), signal.category(), signal.content(),
                        signal.techTerms(), signal.confirmStatus(), signal.sourceType()))
                .toList();

        List<MatchingEngine.MatchItem> items = engine.evaluate(requirements, facts);
        List<InterviewFocusService.FocusItem> focus = focusService.generate(items);
        return new MatchAnalysis(resumeId, jobId, items, summarize(items), focus, focusNotice(job, focus));
    }

    /** 读取最近一次已保存的匹配结果；没有结果时抛 {@code MATCH_NOT_READY}。 */
    public MatchAnalysis latest(long resumeId, long jobId) {
        resumeService.require(resumeId);
        JobService.JobDetail job = jobService.get(jobId);
        List<MatchingMatchMapper.MatchRow> rows = matchMapper.listByPair(resumeId, jobId);

        boolean hasActiveRequirements = job.requirements().stream().anyMatch(this::isActiveRequirement);
        if (rows.isEmpty() && hasActiveRequirements) {
            throw new BusinessException(ErrorCode.MATCH_NOT_READY,
                    "尚未生成匹配结果，请先点击「开始匹配」");
        }
        List<MatchingEngine.MatchItem> items = rows.stream().map(this::toMatchItem).toList();
        List<InterviewFocusService.FocusItem> focus = focusService.generate(items);
        return new MatchAnalysis(resumeId, jobId, items, summarize(items), focus, focusNotice(job, focus));
    }

    /** 没有 JD 或没有可用要求时，给出明确、可执行的提示（TASK-075 验收）。 */
    private static String focusNotice(JobService.JobDetail job, List<InterviewFocusService.FocusItem> focus) {
        if (!focus.isEmpty()) {
            return null;
        }
        String rawText = job.job().getRawText();
        if (rawText == null || rawText.isBlank()) {
            return "当前岗位还没有 JD 原文，无法生成面试重点。请先在「岗位 JD」粘贴或上传 JD 并解析要求。";
        }
        return "当前岗位没有可用的要求，无法生成面试重点。请先在「岗位 JD」确认要求后重新匹配。";
    }

    private MatchingEngine.MatchItem toMatchItem(MatchingMatchMapper.MatchRow row) {
        return new MatchingEngine.MatchItem(
                row.requirementId(),
                row.category(),
                row.skill(),
                row.level(),
                row.evidenceHint(),
                row.status(),
                parseFactIds(row.factIds()),
                row.gapQuestion(),
                row.evidenceScore());
    }

    private List<Long> parseFactIds(String raw) {
        if (raw == null || raw.isBlank()) {
            return List.of();
        }
        try {
            List<Long> ids = objectMapper.readValue(raw, new TypeReference<List<Long>>() { });
            if (ids == null) {
                return List.of();
            }
            return ids.stream()
                    .filter(java.util.Objects::nonNull)
                    .distinct()
                    .sorted()
                    .toList();
        } catch (Exception error) {
            // 持久化由本服务写入，正常不会损坏；损坏时不把错误 id 当作证据
            return List.of();
        }
    }

    private boolean isActiveRequirement(JobMapper.RequirementRow requirement) {
        String status = requirement.getConfirmStatus();
        return !"REJECTED".equals(status) && !"DELETED".equals(status);
    }

    private MatchingEngine.RequirementInput toRequirementInput(JobMapper.RequirementRow row) {
        return new MatchingEngine.RequirementInput(
                row.getId(), row.getCategory(), row.getSkill(), row.getLevel(),
                row.getEvidenceHint(), row.getConfirmStatus());
    }

    private static MatchSummary summarize(List<MatchingEngine.MatchItem> items) {
        int matched = 0;
        int partiallyMatched = 0;
        int notEvidenced = 0;
        int needsConfirmation = 0;
        int userConfirmedGap = 0;
        for (MatchingEngine.MatchItem item : items) {
            switch (item.status()) {
                case MatchingEngine.STATUS_MATCHED -> matched++;
                case MatchingEngine.STATUS_PARTIALLY_MATCHED -> partiallyMatched++;
                case MatchingEngine.STATUS_NOT_EVIDENCED -> notEvidenced++;
                case MatchingEngine.STATUS_NEEDS_CONFIRMATION -> needsConfirmation++;
                case MatchingEngine.STATUS_USER_CONFIRMED_GAP -> userConfirmedGap++;
                default -> {
                    // 未知状态不进入任何计数；状态下发仍保留原值，便于诊断
                }
            }
        }
        return new MatchSummary(items.size(), matched, partiallyMatched, notEvidenced,
                needsConfirmation, userConfirmedGap);
    }

    /** 一次匹配分析的完整结果。 */
    public record MatchAnalysis(
            long resumeId,
            long jobId,
            List<MatchingEngine.MatchItem> items,
            MatchSummary summary,
            List<InterviewFocusService.FocusItem> focus,
            String focusNotice) {
    }

    /** 状态计数（不含百分比）。 */
    public record MatchSummary(
            int total,
            int matched,
            int partiallyMatched,
            int notEvidenced,
            int needsConfirmation,
            int userConfirmedGap) {
    }
}
