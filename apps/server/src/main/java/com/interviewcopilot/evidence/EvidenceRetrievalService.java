package com.interviewcopilot.evidence;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Service;

import com.interviewcopilot.ai.TokenEstimator;
import com.interviewcopilot.common.error.BusinessException;
import com.interviewcopilot.common.error.ErrorCode;

/**
 * 证据检索（TASK-076）。
 *
 * <p>检索链（ADR-021 / ADR-022）：
 * <ol>
 *   <li>问题关键词抽取（{@link QueryKeywordExtractor}）；</li>
 *   <li>FTS5 召回（中文/异常时降级为 LIKE；FTS5 不可用时走回退索引 {@code project_fact_index}）；</li>
 *   <li>结构化过滤：必须按 `resume_id`，只允许
 *       {@code CONFIRMED}（非 AI_INFERRED/GENERAL_KNOWLEDGE）或
 *       {@code PENDING + RESUME_EXTRACTED}；`REJECTED/DELETED` 永不返回；</li>
 *   <li>去重 + 相关性排序 + TopK（默认 8）；</li>
 *   <li>预算裁剪：总预算 ≤ {@code context_window * 35%}，至少保留 3 条。</li>
 * </ol>
 *
 * <p>**绝不读取 `resume_document.content_text` 全文**：本类只查询 `project_fact` /
 * 证据索引 / `job_requirement` / `project_experience`，不查询简历原文，也不把全文拼进任何结果。
 * 同时返回岗位要求（排除 REJECTED/DELETED）与覆盖统计，供 TASK-077 三区 Prompt 使用。
 */
@Service
public class EvidenceRetrievalService {

    public static final int DEFAULT_TOP_K = 8;
    public static final int MIN_FACTS = 3;
    public static final int DEFAULT_CONTEXT_WINDOW_TOKENS = 8_192;
    public static final double BUDGET_RATIO = 0.35;

    private static final int MIN_CANDIDATE_LIMIT = 200;
    private static final int MAX_CANDIDATE_LIMIT = 1_000;
    private static final int FACT_OVERHEAD_TOKENS = 8;

    private static final Logger log = LoggerFactory.getLogger(EvidenceRetrievalService.class);

    private static final String FACT_COLUMNS = """
            p.id, p.resume_id, p.project_id, pe.name AS project_name,
            p.category, p.content, p.tech_terms, p.source_type, p.confirm_status,
            (SELECT s.excerpt FROM project_fact_source s
              WHERE s.fact_id = p.id ORDER BY s.id LIMIT 1) AS excerpt,
            (SELECT s.source_kind FROM project_fact_source s
              WHERE s.fact_id = p.id ORDER BY s.id LIMIT 1) AS source_kind
            """;

    /** 只有"合法证据"可以进入检索结果（ADR-022 L1）。 */
    private static final String ELIGIBILITY = """
            (p.confirm_status IN ('PENDING','CONFIRMED')
             AND p.source_type NOT IN ('AI_INFERRED','GENERAL_KNOWLEDGE')
             AND (p.confirm_status = 'CONFIRMED' OR p.source_type = 'RESUME_EXTRACTED'))
            """;

    private static final RowMapper<EvidenceFact> FACT_MAPPER = (rs, rowNum) -> {
        Object rawProjectId = rs.getObject("project_id");
        Long projectId = rawProjectId == null ? null : ((Number) rawProjectId).longValue();
        return new EvidenceFact(
                rs.getLong("id"),
                rs.getLong("resume_id"),
                projectId,
                rs.getString("project_name"),
                rs.getString("category"),
                rs.getString("content"),
                rs.getString("tech_terms"),
                rs.getString("source_type"),
                rs.getString("confirm_status"),
                rs.getString("excerpt"),
                rs.getString("source_kind"));
    };

    private static final RowMapper<JobRequirementEvidence> REQUIREMENT_MAPPER = (rs, rowNum) ->
            new JobRequirementEvidence(
                    rs.getLong("id"),
                    rs.getString("category"),
                    rs.getString("skill"),
                    rs.getString("level"),
                    rs.getString("evidence_hint"));

    private final JdbcTemplate jdbcTemplate;
    private final FtsSupport ftsSupport;
    private final TokenEstimator tokenEstimator;

    public EvidenceRetrievalService(
            JdbcTemplate jdbcTemplate, FtsSupport ftsSupport, TokenEstimator tokenEstimator) {
        this.jdbcTemplate = jdbcTemplate;
        this.ftsSupport = ftsSupport;
        this.tokenEstimator = tokenEstimator;
    }

    /** 默认 TopK 的检索。 */
    public EvidenceSet retrieve(String question, long resumeId, Long jobId, Integer contextWindowTokens) {
        return retrieve(question, resumeId, jobId, contextWindowTokens, null);
    }

    /**
     * 检索证据集。
     *
     * @param question             用户问题（可为空；为空返回空证据与岗位要求）
     * @param resumeId             简历 id（必须存在）
     * @param jobId                岗位 id（可为 null；不存在时抛 JOB_NOT_FOUND）
     * @param contextWindowTokens  模型上下文窗口（可为 null，默认 8192）
     * @param topK                 证据条数上限（可为 null，默认 8）
     */
    public EvidenceSet retrieve(
            String question, long resumeId, Long jobId, Integer contextWindowTokens, Integer topK) {
        validateResume(resumeId);
        List<JobRequirementEvidence> jobRequirements = loadJobRequirements(jobId);

        int effectiveTopK = topK == null || topK <= 0 ? DEFAULT_TOP_K : topK;
        int contextWindow = contextWindowTokens == null || contextWindowTokens <= 0
                ? DEFAULT_CONTEXT_WINDOW_TOKENS
                : contextWindowTokens;
        Set<String> keywords = QueryKeywordExtractor.extract(question);

        int candidateLimit = candidateLimit(effectiveTopK);
        SearchOutcome outcome = search(keywords, resumeId, candidateLimit);
        List<EvidenceFact> ranked = rank(outcome.candidates(), keywords);

        int topCount = Math.min(effectiveTopK, ranked.size());
        List<EvidenceFact> topCandidates = ranked.subList(0, topCount);
        int budgetTokens = Math.max(1, (int) Math.floor(contextWindow * BUDGET_RATIO));
        int minFacts = Math.min(MIN_FACTS, topCandidates.size());

        List<EvidenceFact> selected = new ArrayList<>();
        int usedTokens = 0;
        for (EvidenceFact fact : topCandidates) {
            int cost = factTokenCost(fact);
            boolean mustKeep = selected.size() < minFacts;
            if (mustKeep || usedTokens + cost <= budgetTokens) {
                selected.add(fact);
                usedTokens += cost;
            }
        }

        EvidenceCoverage coverage = new EvidenceCoverage(
                ftsSupport.isAvailable(),
                outcome.usedFts(),
                effectiveTopK,
                keywords.size(),
                ranked.size(),
                topCount,
                selected.size(),
                ranked.size() - topCount,
                topCount - selected.size(),
                budgetTokens,
                usedTokens,
                jobRequirements.size(),
                !selected.isEmpty());

        log.debug("evidence retrieved: keywords={}, candidates={}, topK={}, returned={}, usedFts={}",
                keywords.size(), ranked.size(), effectiveTopK, selected.size(), outcome.usedFts());

        return new EvidenceSet(List.copyOf(selected), List.copyOf(jobRequirements), coverage);
    }

    // ---------- 校验与岗位要求 ----------

    /**
     * 只校验目标是否存在（供 TASK-080 问答 preflight 使用，避免 SSE 已开始后才报 404）。
     */
    public void validateTargets(long resumeId, Long jobId) {
        validateResume(resumeId);
        validateJob(jobId);
    }

    private void validateResume(long resumeId) {
        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM resume_document WHERE id = ?", Integer.class, resumeId);
        if (count == null || count == 0) {
            throw new BusinessException(ErrorCode.PROFILE_RESUME_NOT_FOUND, "简历不存在或已被删除");
        }
    }

    private void validateJob(Long jobId) {
        if (jobId == null) {
            return;
        }
        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM job_profile WHERE id = ?", Integer.class, jobId);
        if (count == null || count == 0) {
            throw new BusinessException(ErrorCode.JOB_NOT_FOUND, "岗位不存在或已被删除");
        }
    }

    private List<JobRequirementEvidence> loadJobRequirements(Long jobId) {
        validateJob(jobId);
        if (jobId == null) {
            return List.of();
        }
        return jdbcTemplate.query("""
                SELECT id, category, skill, level, evidence_hint
                FROM job_requirement
                WHERE job_id = ? AND confirm_status NOT IN ('REJECTED','DELETED')
                ORDER BY CASE category
                           WHEN 'MUST' THEN 0 WHEN 'NICE' THEN 1 WHEN 'EXPERIENCE' THEN 2
                           WHEN 'DOMAIN' THEN 3 ELSE 4 END,
                         sort_order, id
                """, REQUIREMENT_MAPPER, jobId);
    }

    // ---------- 召回 ----------

    private SearchOutcome search(Set<String> keywords, long resumeId, int candidateLimit) {
        if (keywords.isEmpty()) {
            return new SearchOutcome(List.of(), false);
        }
        List<EvidenceFact> candidates = new ArrayList<>();
        boolean ftsAvailable = ftsSupport.isAvailable();
        boolean usedFts = false;

        List<String> asciiKeywords = keywords.stream()
                .filter(QueryKeywordExtractor::isAsciiKeyword)
                .toList();
        if (ftsAvailable && !asciiKeywords.isEmpty()) {
            try {
                candidates.addAll(searchFts(buildFtsQuery(asciiKeywords), resumeId, candidateLimit));
                usedFts = true;
            } catch (RuntimeException error) {
                // FTS 语法/索引异常不应拖垮问答：降级到 LIKE
                log.warn("fts evidence query failed ({}); falling back to like",
                        error.getClass().getSimpleName());
            }
        }

        if (ftsAvailable) {
            Set<String> likeKeywords = new LinkedHashSet<>();
            if (!usedFts) {
                likeKeywords.addAll(keywords);
            } else {
                // 中文在 unicode61 下分词不可靠：中文关键词总是用 LIKE 补召回
                for (String keyword : keywords) {
                    if (!QueryKeywordExtractor.isAsciiKeyword(keyword)) {
                        likeKeywords.add(keyword);
                    }
                }
                if (candidates.isEmpty()) {
                    likeKeywords.addAll(keywords);
                }
            }
            if (!likeKeywords.isEmpty()) {
                try {
                    candidates.addAll(searchLikeFromFacts(likeKeywords, resumeId, candidateLimit));
                } catch (RuntimeException error) {
                    log.warn("like evidence query failed ({}); keeping fts candidates",
                            error.getClass().getSimpleName());
                }
            }
        } else {
            try {
                candidates.addAll(searchLikeFromFallback(keywords, resumeId, candidateLimit));
            } catch (RuntimeException error) {
                log.warn("fallback index query failed ({}); using fact table like",
                        error.getClass().getSimpleName());
                try {
                    candidates.addAll(searchLikeFromFacts(keywords, resumeId, candidateLimit));
                } catch (RuntimeException ignored) {
                    log.warn("fact table like query failed ({})",
                            ignored.getClass().getSimpleName());
                }
            }
        }
        return new SearchOutcome(candidates, usedFts);
    }

    private List<EvidenceFact> searchFts(String ftsQuery, long resumeId, int candidateLimit) {
        String sql = "SELECT " + FACT_COLUMNS
                + " FROM project_fact_fts"
                + " JOIN project_fact p ON p.id = project_fact_fts.fact_id"
                + " LEFT JOIN project_experience pe ON pe.id = p.project_id"
                + " WHERE project_fact_fts MATCH ?"
                + " AND p.resume_id = ?"
                + " AND " + ELIGIBILITY
                + " ORDER BY bm25(project_fact_fts) LIMIT ?";
        return jdbcTemplate.query(sql, FACT_MAPPER, ftsQuery, resumeId, candidateLimit);
    }

    private List<EvidenceFact> searchLikeFromFacts(
            Set<String> keywords, long resumeId, int candidateLimit) {
        List<Object> args = new ArrayList<>();
        args.add(resumeId);
        String clause = likeClause("p", keywords, args);
        args.add(candidateLimit);
        String sql = "SELECT " + FACT_COLUMNS
                + " FROM project_fact p"
                + " LEFT JOIN project_experience pe ON pe.id = p.project_id"
                + " WHERE p.resume_id = ? AND " + ELIGIBILITY
                + " AND (" + clause + ")"
                + " ORDER BY CASE p.confirm_status WHEN 'CONFIRMED' THEN 0 ELSE 1 END, p.id"
                + " LIMIT ?";
        return jdbcTemplate.query(sql, FACT_MAPPER, args.toArray());
    }

    private List<EvidenceFact> searchLikeFromFallback(
            Set<String> keywords, long resumeId, int candidateLimit) {
        List<Object> args = new ArrayList<>();
        args.add(resumeId);
        String clause = likeClause("i", keywords, args);
        args.add(candidateLimit);
        String sql = "SELECT " + FACT_COLUMNS
                + " FROM project_fact_index i"
                + " JOIN project_fact p ON p.id = i.fact_id"
                + " LEFT JOIN project_experience pe ON pe.id = p.project_id"
                + " WHERE p.resume_id = ? AND " + ELIGIBILITY
                + " AND (" + clause + ")"
                + " ORDER BY CASE p.confirm_status WHEN 'CONFIRMED' THEN 0 ELSE 1 END, p.id"
                + " LIMIT ?";
        return jdbcTemplate.query(sql, FACT_MAPPER, args.toArray());
    }

    private static String likeClause(String alias, Set<String> keywords, List<Object> args) {
        StringBuilder clause = new StringBuilder();
        for (String keyword : keywords) {
            if (clause.length() > 0) {
                clause.append(" OR ");
            }
            clause.append("(").append(alias).append(".content LIKE ? ESCAPE '!'")
                    .append(" OR COALESCE(").append(alias).append(".tech_terms,'') LIKE ? ESCAPE '!')");
            String pattern = "%" + escapeLike(keyword.toLowerCase(Locale.ROOT)) + "%";
            args.add(pattern);
            args.add(pattern);
        }
        return clause.toString();
    }

    private static String escapeLike(String value) {
        return value.replace("!", "!!").replace("%", "!%").replace("_", "!_");
    }

    private static String buildFtsQuery(List<String> keywords) {
        StringBuilder query = new StringBuilder();
        for (String keyword : keywords) {
            if (query.length() > 0) {
                query.append(" OR ");
            }
            query.append('"').append(keyword.replace("\"", "\"\"")).append('"');
        }
        return query.toString();
    }

    private static int candidateLimit(int topK) {
        long requested = (long) topK * 5L;
        long bounded = Math.max(MIN_CANDIDATE_LIMIT, Math.min(MAX_CANDIDATE_LIMIT, requested));
        return (int) bounded;
    }

    // ---------- 排序与预算 ----------

    private static List<EvidenceFact> rank(List<EvidenceFact> candidates, Set<String> keywords) {
        Map<Long, EvidenceFact> deduplicated = new LinkedHashMap<>();
        for (EvidenceFact fact : candidates) {
            deduplicated.putIfAbsent(fact.id(), fact);
        }
        return deduplicated.values().stream()
                .sorted(Comparator
                        .comparingInt((EvidenceFact fact) -> relevance(fact, keywords)).reversed()
                        .thenComparingInt(fact -> "CONFIRMED".equals(fact.confirmStatus()) ? 0 : 1)
                        .thenComparingLong(EvidenceFact::id))
                .toList();
    }

    private static int relevance(EvidenceFact fact, Set<String> keywords) {
        String content = lower(fact.content());
        String terms = lower(fact.techTerms());
        int score = 0;
        for (String keyword : keywords) {
            String lowered = keyword.toLowerCase(Locale.ROOT);
            if (terms.contains(lowered)) {
                score += 3;
            }
            if (content.contains(lowered)) {
                score += 2;
            }
        }
        return score;
    }

    private static String lower(String value) {
        return value == null ? "" : value.toLowerCase(Locale.ROOT);
    }

    private int factTokenCost(EvidenceFact fact) {
        return tokenEstimator.estimate(fact.content())
                + tokenEstimator.estimate(fact.techTerms())
                + tokenEstimator.estimate(fact.excerpt())
                + FACT_OVERHEAD_TOKENS;
    }

    private record SearchOutcome(List<EvidenceFact> candidates, boolean usedFts) {
    }
}
