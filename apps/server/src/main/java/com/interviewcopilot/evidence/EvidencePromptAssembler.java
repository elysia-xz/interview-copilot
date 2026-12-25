package com.interviewcopilot.evidence;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import com.interviewcopilot.ai.AssembledPrompt;
import com.interviewcopilot.ai.TokenEstimator;
import com.interviewcopilot.common.error.BusinessException;
import com.interviewcopilot.common.error.ErrorCode;
import com.interviewcopilot.prompt.PromptService;
import com.interviewcopilot.prompt.dto.PromptTemplateResponse;

/**
 * 证据化问答的三区 Prompt 组装（TASK-077）。
 *
 * <p>严格按「区1 用户事实 → 区2 岗位要求 → 区3 通用知识」渲染模板：
 * <ul>
 *   <li>区1 只来自 {@link EvidenceSet#facts()}，每条带 fact_id、来源与确认状态；</li>
 *   <li>区2 只来自 {@link EvidenceSet#jobRequirements()}，保留 MUST/NICE 等类别；</li>
 *   <li>区3 是固定的通用知识规则，不注入任何用户内容；</li>
 *   <li>所有动态值先清洗边界标记/区标题，防止数据伪造分区；</li>
 *   <li>只做一次变量替换，不递归展开数据中的 <code>{{...}}</code>。</li>
 * </ul>
 *
 * <p>输出 {@link AssembledPrompt} 与 V0.1 装配结果兼容；本任务不直接调用模型。
 */
@Component
public class EvidencePromptAssembler {

    public static final String TEMPLATE_CODE = "QA_EVIDENCE";

    static final String ZONE1_START = "<<<ZONE1_USER_FACTS_START>>>";
    static final String ZONE1_END = "<<<ZONE1_USER_FACTS_END>>>";
    static final String ZONE2_START = "<<<ZONE2_JOB_REQUIREMENTS_START>>>";
    static final String ZONE2_END = "<<<ZONE2_JOB_REQUIREMENTS_END>>>";
    static final String ZONE3_START = "<<<ZONE3_GENERAL_KNOWLEDGE_START>>>";
    static final String ZONE3_END = "<<<ZONE3_GENERAL_KNOWLEDGE_END>>>";

    private static final List<String> BOUNDARY_TOKENS = List.of(
            ZONE1_START, ZONE1_END,
            ZONE2_START, ZONE2_END,
            ZONE3_START, ZONE3_END,
            "[区1 用户事实]", "[区2 岗位要求]", "[区3 通用知识]");

    private static final Pattern VARIABLE = Pattern.compile("\\{\\{\\s*([a-zA-Z0-9_]+)\\s*}}");

    private static final Logger log = LoggerFactory.getLogger(EvidencePromptAssembler.class);

    private final PromptService promptService;
    private final TokenEstimator tokenEstimator;

    public EvidencePromptAssembler(PromptService promptService, TokenEstimator tokenEstimator) {
        this.promptService = promptService;
        this.tokenEstimator = tokenEstimator;
    }

    /**
     * 组装三区 Prompt。
     *
     * @param evidence   证据集（可为空/null，按空证据降级）
     * @param question   用户问题
     * @param answerMode 回答模式（空则 STANDARD）
     */
    public AssembledPrompt assemble(EvidenceSet evidence, String question, String answerMode) {
        PromptTemplateResponse template = promptService.findByCode(TEMPLATE_CODE);
        if (template == null || template.content() == null) {
            throw new BusinessException(ErrorCode.COMMON_INTERNAL_ERROR,
                    "缺少证据问答提示词模板，请检查数据库迁移");
        }

        EvidenceSet safe = evidence == null
                ? new EvidenceSet(List.of(), List.of(), null)
                : evidence;
        AnswerMode mode = AnswerMode.fromOrDefault(answerMode);
        String safeQuestion = sanitize(question);

        Map<String, String> values = new LinkedHashMap<>();
        values.put("question", safeQuestion);
        values.put("answer_mode", sanitize(mode.name() + "（" + mode.label() + "）\n" + mode.instruction()));
        values.put("user_facts", sanitize(renderFacts(safe.facts())));
        values.put("job_requirements", sanitize(renderRequirements(safe.jobRequirements())));
        values.put("evidence_coverage", sanitize(renderCoverage(safe.coverage())));

        String rendered = render(template.content(), values);
        int estimated = tokenEstimator.estimate(rendered) + tokenEstimator.estimate(safeQuestion);
        log.debug("evidence prompt assembled: facts={}, requirements={}, chars={}",
                safe.facts() == null ? 0 : safe.facts().size(),
                safe.jobRequirements() == null ? 0 : safe.jobRequirements().size(),
                rendered.length());
        return new AssembledPrompt(rendered, List.of(), safeQuestion, estimated, false, 0, TEMPLATE_CODE);
    }

    private static String renderFacts(List<EvidenceFact> facts) {
        if (facts == null || facts.isEmpty()) {
            return "（无可用事实证据）";
        }
        StringBuilder out = new StringBuilder();
        for (EvidenceFact fact : facts) {
            if (fact == null) {
                continue;
            }
            if (out.length() > 0) {
                out.append('\n');
            }
            out.append("- [fact_id=").append(fact.id())
                    .append("] [category=").append(textOr(fact.category()))
                    .append("] [source=").append(textOr(fact.sourceType()))
                    .append("] [status=").append(textOr(fact.confirmStatus())).append(']');
            if (fact.projectName() != null && !fact.projectName().isBlank()) {
                out.append(" [project=").append(fact.projectName()).append(']');
            }
            out.append("\n  内容：").append(textOr(fact.content()));
            if (fact.excerpt() != null && !fact.excerpt().isBlank()) {
                out.append("\n  原文：").append(fact.excerpt());
            }
        }
        return out.length() == 0 ? "（无可用事实证据）" : out.toString();
    }

    private static String renderRequirements(List<JobRequirementEvidence> requirements) {
        if (requirements == null || requirements.isEmpty()) {
            return "（未提供岗位要求）";
        }
        StringBuilder out = new StringBuilder();
        for (JobRequirementEvidence requirement : requirements) {
            if (requirement == null) {
                continue;
            }
            if (out.length() > 0) {
                out.append('\n');
            }
            out.append("- [requirement_id=").append(requirement.id())
                    .append("] [category=").append(textOr(requirement.category()))
                    .append("] ").append(textOr(requirement.skill()));
            if (requirement.level() != null && !requirement.level().isBlank()) {
                out.append("（程度：").append(requirement.level()).append('）');
            }
            if (requirement.evidenceHint() != null && !requirement.evidenceHint().isBlank()) {
                out.append("\n  JD 原文：").append(requirement.evidenceHint());
            }
        }
        return out.length() == 0 ? "（未提供岗位要求）" : out.toString();
    }

    private static String renderCoverage(EvidenceCoverage coverage) {
        if (coverage == null) {
            return "（无证据覆盖信息）";
        }
        String backend = coverage.fts5() ? "FTS5" : "回退/LIKE";
        return "可用事实 " + coverage.returnedCount() + "/" + coverage.candidateCount()
                + " 条；岗位要求 " + coverage.jobRequirementCount()
                + " 条；是否有证据：" + (coverage.hasEvidence() ? "是" : "否")
                + "；TopK=" + coverage.topK()
                + "；检索后端=" + backend
                + (coverage.usedFts() ? "（已使用 FTS5）" : "")
                + "；预算 " + coverage.usedTokens() + "/" + coverage.budgetTokens() + " token"
                + "；候选裁剪 " + coverage.droppedByTopK()
                + " 条；预算裁剪 " + coverage.droppedByBudget()
                + " 条；关键词数 " + coverage.keywordCount();
    }

    private static String render(String template, Map<String, String> values) {
        Matcher matcher = VARIABLE.matcher(template);
        StringBuilder out = new StringBuilder();
        while (matcher.find()) {
            String name = matcher.group(1);
            String replacement = values.get(name);
            if (replacement == null) {
                // 未知变量保底保留原样（与 PromptAssembler 的宽松语义一致）
                replacement = matcher.group(0);
            }
            matcher.appendReplacement(out, Matcher.quoteReplacement(replacement));
        }
        matcher.appendTail(out);
        return out.toString();
    }

    /** 清洗动态数据中的分区边界，防止注入伪造的区起止标记。 */
    static String sanitize(String value) {
        if (value == null) {
            return "";
        }
        String result = value;
        for (String boundary : BOUNDARY_TOKENS) {
            result = result.replace(boundary, "[已移除边界标记]");
        }
        return result;
    }

    private static String textOr(String value) {
        return value == null || value.isBlank() ? "UNKNOWN" : value;
    }
}
