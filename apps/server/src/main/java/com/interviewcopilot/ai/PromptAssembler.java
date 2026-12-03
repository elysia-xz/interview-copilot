package com.interviewcopilot.ai;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import com.interviewcopilot.common.config.AppProperties;
import com.interviewcopilot.prompt.PromptService;
import com.interviewcopilot.prompt.dto.PromptTemplateResponse;
import com.interviewcopilot.provider.entity.AiModel;
import com.interviewcopilot.provider.repository.AiModelMapper;

/**
 * 系统提示词与上下文的装配器（TASK-024，基线 §8 / AI-INTEGRATION.md）。
 *
 * <p>三件事：
 * <ol>
 *   <li><b>模板选择优先级</b>：会话 {@code systemPrompt}（覆盖） &gt; {@code promptCode} 模板 &gt; 默认 {@code QA_DEFAULT}；</li>
 *   <li><b>变量替换</b>：{@code {{question}}}、{@code {{context}}}、{@code {{scene}}}；
 *       未定义变量保留原样并 WARN（不抛异常，避免用户配置一个未知变量就整条链路失败）；</li>
 *   <li><b>上下文装配</b>：最近 N 条 {@code COMPLETED} 消息（按 seq 升序）+ 当前问题，
 *       超字符预算（{@code context_window * 3}）时从最旧开始丢弃，并记录 {@code TRUNCATED} 日志（不含内容）。</li>
 * </ol>
 *
 * <p>本类不做数据库写入，也不调用 AI；纯装配，便于单测。
 */
@Component
public class PromptAssembler {

    private static final Logger log = LoggerFactory.getLogger(PromptAssembler.class);

    /** 模板变量占位符：{@code {{name}}}。 */
    private static final Pattern VARIABLE = Pattern.compile("\\{\\{\\s*([a-zA-Z0-9_]+)\\s*}}");

    /** {@code context_window} 缺失时的保守默认值（token），避免无上限装配。 */
    static final int DEFAULT_CONTEXT_WINDOW_TOKENS = 8_192;
    /** 每 token 折算字符数（与 TokenEstimator 的 chars/4 口径一致）。 */
    static final int CHARS_PER_TOKEN = 4;

    private final PromptService promptService;
    private final AiModelMapper modelMapper;
    private final TokenEstimator tokenEstimator;
    private final AppProperties appProperties;

    public PromptAssembler(
            PromptService promptService,
            AiModelMapper modelMapper,
            TokenEstimator tokenEstimator,
            AppProperties appProperties) {
        this.promptService = promptService;
        this.modelMapper = modelMapper;
        this.tokenEstimator = tokenEstimator;
        this.appProperties = appProperties;
    }

    /**
     * 装配。
     *
     * @param sessionSystemPrompt 会话级覆盖提示词（可为 {@code null}）
     * @param promptCode          会话选择的模板 code（可为 {@code null}）
     * @param scene               场景（{@code QA}/{@code MOCK_INTERVIEW}/{@code WRITTEN_TEST}）
     * @param question            当前问题
     * @param history             会话历史（调用方已按 seq 升序取最近 N 条；本方法只做状态过滤与预算截断）
     * @param modelKey            当前模型（用于读取 {@code context_window}；可为 {@code null}）
     */
    public AssembledPrompt assemble(
            String sessionSystemPrompt,
            String promptCode,
            String scene,
            String question,
            List<HistoryMessage> history,
            String modelKey) {

        String resolvedScene = scene == null || scene.isBlank() ? "QA" : scene;
        ResolvedTemplate template = resolveTemplate(sessionSystemPrompt, promptCode);

        List<HistoryMessage> completed = filterCompleted(history);
        int limit = Math.max(1, appProperties.getChat().getContextMessageLimit());
        List<HistoryMessage> recent = tail(completed, limit);

        int budgetChars = contextBudgetChars(modelKey);

        // 先渲染"上下文"变量（历史消息文本），再渲染整体模板
        String contextText = renderHistory(recent);
        String rendered = renderTemplate(template.content(), question, contextText, resolvedScene);

        // 超预算：从最旧开始丢弃历史消息
        int dropped = 0;
        boolean truncated = false;
        List<HistoryMessage> kept = new ArrayList<>(recent);
        while (!kept.isEmpty()
                && totalChars(rendered, question, kept) > budgetChars) {
            HistoryMessage removed = kept.remove(0);
            dropped++;
            truncated = true;
            // 重新渲染 context 变量（内容变化会影响长度）
            rendered = renderTemplate(template.content(), question, renderHistory(kept), resolvedScene);
            log.debug("prompt context truncated: dropped seq={}", removed.seq());
        }

        if (truncated) {
            // 只记录数量与预算，不记录任何消息内容
            log.info("TRUNCATED prompt context (dropped={}, budgetChars={}, limit={})",
                    dropped, budgetChars, limit);
        }
        if (kept.isEmpty() && totalChars(rendered, question, kept) > budgetChars) {
            // 历史已全部丢弃但模板+问题本身仍超预算：best-effort 继续，但明确告警
            log.warn("TRUNCATED prompt alone exceeds budget (budgetChars={}); "
                    + "consider raising context_window or shortening the template", budgetChars);
        }

        List<AssembledPrompt.ChatTurn> turns = new ArrayList<>(kept.size());
        for (HistoryMessage message : kept) {
            turns.add(new AssembledPrompt.ChatTurn(message.role(), message.content()));
        }

        int estimated = tokenEstimator.estimate(rendered) + tokenEstimator.estimate(question);
        for (AssembledPrompt.ChatTurn turn : turns) {
            estimated += tokenEstimator.estimate(turn.content());
        }

        return new AssembledPrompt(
                rendered, turns, question, estimated, truncated, dropped, template.code());
    }

    /** 只保留带内容的历史（状态过滤由调用方的 SQL 完成，这里做防御性过滤）。 */
    private static List<HistoryMessage> filterCompleted(List<HistoryMessage> history) {
        if (history == null || history.isEmpty()) {
            return List.of();
        }
        List<HistoryMessage> result = new ArrayList<>(history.size());
        for (HistoryMessage message : history) {
            if (message == null || message.content() == null || message.content().isEmpty()) {
                continue;
            }
            result.add(message);
        }
        return result;
    }

    /** 取末尾 N 条（保持原有升序）。 */
    private static List<HistoryMessage> tail(List<HistoryMessage> messages, int limit) {
        if (messages.size() <= limit) {
            return messages;
        }
        return new ArrayList<>(messages.subList(messages.size() - limit, messages.size()));
    }

    /**
     * 字符预算 = {@code context_window * 3}（基线 §8）。
     *
     * <p>{@code context_window} 为空时用保守默认 8k token，并记录一次 INFO（仅首次可读性考虑，
     * 这里按调用记录 DEBUG 避免刷屏）。
     */
    private int contextBudgetChars(String modelKey) {
        Integer contextWindow = null;
        if (modelKey != null && !modelKey.isBlank()) {
            // 预算估算只依赖 context_window；V0.1 模型 key 在库内通常唯一，取第一个匹配即可
            AiModel model = modelMapper.findFirstByModelKey(modelKey);
            if (model != null) {
                contextWindow = model.getContextWindow();
            }
        }
        if (contextWindow == null || contextWindow <= 0) {
            log.debug("context_window unknown for modelKey={}; using conservative default", modelKey);
            contextWindow = DEFAULT_CONTEXT_WINDOW_TOKENS;
        }
        return contextWindow * CHARS_PER_TOKEN - CHARS_PER_TOKEN; // 留 1 token 余量
    }

    private static int totalChars(String systemPrompt, String question, List<HistoryMessage> history) {
        int chars = systemPrompt == null ? 0 : systemPrompt.length();
        chars += question == null ? 0 : question.length();
        for (HistoryMessage message : history) {
            chars += message.content() == null ? 0 : message.content().length();
        }
        return chars;
    }

    private static String renderHistory(List<HistoryMessage> history) {
        if (history.isEmpty()) {
            return "（无）";
        }
        StringBuilder sb = new StringBuilder();
        for (HistoryMessage message : history) {
            sb.append(message.role()).append(": ").append(message.content()).append('\n');
        }
        return sb.toString().trim();
    }

    /**
     * 变量替换：已知变量替换为值，未知变量**保留原样**并 WARN。
     */
    String renderTemplate(String template, String question, String context, String scene) {
        if (template == null || template.isEmpty()) {
            return "";
        }
        Map<String, String> values = Map.of(
                "question", question == null ? "" : question,
                "context", context == null ? "" : context,
                "scene", scene == null ? "" : scene);

        Matcher matcher = VARIABLE.matcher(template);
        StringBuilder out = new StringBuilder();
        while (matcher.find()) {
            String name = matcher.group(1);
            String replacement = values.get(name);
            if (replacement == null) {
                log.warn("prompt template contains unknown variable {{}}; left as-is", name);
                matcher.appendReplacement(out, Matcher.quoteReplacement(matcher.group(0)));
            } else {
                matcher.appendReplacement(out, Matcher.quoteReplacement(replacement));
            }
        }
        matcher.appendTail(out);
        return out.toString();
    }

    /** 模板解析结果。 */
    private record ResolvedTemplate(String code, String content) {
    }

    /**
     * 优先级：会话覆盖 &gt; promptCode 模板 &gt; 默认模板 &gt; 内置兜底文案。
     */
    private ResolvedTemplate resolveTemplate(String sessionSystemPrompt, String promptCode) {
        if (sessionSystemPrompt != null && !sessionSystemPrompt.isBlank()) {
            return new ResolvedTemplate(null, sessionSystemPrompt);
        }
        if (promptCode != null && !promptCode.isBlank()) {
            PromptTemplateResponse template = promptService.findByCode(promptCode);
            if (template != null) {
                return new ResolvedTemplate(template.code(), template.content());
            }
            log.warn("promptCode not found in templates; falling back to default");
        }
        PromptTemplateResponse fallback = promptService.defaultTemplate();
        if (fallback != null) {
            return new ResolvedTemplate(fallback.code(), fallback.content());
        }
        // 理论上 V2 种子保证存在；此处兜底避免空指针
        return new ResolvedTemplate(null, "你是一位技术面试教练。\n问题：{{question}}\n上下文：{{context}}");
    }

    /** 装配输入的历史消息（由调用方从 {@code chat_message} 读取）。 */
    public record HistoryMessage(long seq, String role, String content) {
    }
}
