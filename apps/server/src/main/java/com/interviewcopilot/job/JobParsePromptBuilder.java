package com.interviewcopilot.job;

import org.springframework.stereotype.Component;

import com.interviewcopilot.prompt.entity.PromptTemplate;
import com.interviewcopilot.prompt.repository.PromptTemplateMapper;

/**
 * 构建 JD 智能解析的提示词（TASK-071）。
 *
 * <p>与简历解析保持同一安全边界：
 * <ul>
 *   <li>只读取 JD 模板与传入的 JD 原文，**不读取简历/个人资料表**；</li>
 *   <li>JD 原文是不可信输入：用唯一分隔符包裹，并剔除文本中可能伪造的分隔符；</li>
 *   <li>模板变量只做一次纯文本替换，不递归展开 JD 里的占位符。</li>
 * </ul>
 */
@Component
public class JobParsePromptBuilder {

    /** 模板编码（V5 迁移写入）。 */
    public static final String TEMPLATE_CODE = "JD_PARSE";

    static final String START_MARKER = "<<<JD_DATA_START>>>";
    static final String END_MARKER = "<<<JD_DATA_END>>>";

    private final PromptTemplateMapper promptTemplateMapper;

    public JobParsePromptBuilder(PromptTemplateMapper promptTemplateMapper) {
        this.promptTemplateMapper = promptTemplateMapper;
    }

    /** 生成系统提示词（模板正文，JD 原文作为数据区注入）。 */
    public String buildSystemPrompt(String jdText) {
        PromptTemplate template = template();
        String safeText = sanitize(jdText);
        return template.getContent().replace("{{jd_text}}", safeText);
    }

    /** 模型实际看到的用户消息（固定短语，不含 JD 内容）。 */
    public String buildUserMessage() {
        return "请按系统提示的要求，抽取上面 JD 原文中的结构化信息，只输出 JSON。";
    }

    private PromptTemplate template() {
        PromptTemplate found = promptTemplateMapper.findByCode(TEMPLATE_CODE);
        if (found == null) {
            throw new IllegalStateException("缺少提示词模板：" + TEMPLATE_CODE);
        }
        return found;
    }

    /** 清洗 JD 中伪造的数据区标记，防止"提前关闭数据区"后注入指令。 */
    static String sanitize(String jdText) {
        String text = jdText == null ? "" : jdText;
        return text.replace(END_MARKER, "...").replace(START_MARKER, "...");
    }
}
