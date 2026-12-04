package com.interviewcopilot.profile;

import org.springframework.stereotype.Component;

import com.interviewcopilot.prompt.entity.PromptTemplate;
import com.interviewcopilot.prompt.repository.PromptTemplateMapper;

/**
 * 构建简历解析的提示词（TASK-067）。
 *
 * <p>安全约束（用户要求 5、6）：
 * <ul>
 *   <li>**只包含简历文本，绝不包含任何 JD 内容**——这里根本不读取 `job_*` 表；</li>
 *   <li>简历文本属于不可信输入：用唯一分隔符包裹，并剔除文本中可能伪造的分隔符；</li>
 *   <li>模板变量只做纯文本替换，不做二次模板展开（防止注入 `{{...}}`）。</li>
 * </ul>
 */
@Component
public class ResumeParsePromptBuilder {

    /** 模板编码（V4 迁移写入）。 */
    public static final String TEMPLATE_CODE = "RESUME_PARSE";

    static final String START_MARKER = "<<<RESUME_DATA_START>>>";
    static final String END_MARKER = "<<<RESUME_DATA_END>>>";

    private final PromptTemplateMapper promptTemplateMapper;

    public ResumeParsePromptBuilder(PromptTemplateMapper promptTemplateMapper) {
        this.promptTemplateMapper = promptTemplateMapper;
    }

    /**
     * 生成系统提示词（模板正文）。
     *
     * @param resumeText 简历原文
     */
    public String buildSystemPrompt(String resumeText) {
        PromptTemplate template = template();
        String safeText = sanitize(resumeText);
        // 直接替换变量占位符：不做递归渲染，避免简历里的 {{...}} 被当成模板变量
        return template.getContent().replace("{{resume_text}}", safeText);
    }

    /** 供诊断/测试：模型实际看到的用户消息（固定短语，不含简历内容）。 */
    public String buildUserMessage() {
        return "请按系统提示的要求，抽取上面简历原文中的结构化信息，只输出 JSON。";
    }

    private PromptTemplate template() {
        PromptTemplate found = promptTemplateMapper.findByCode(TEMPLATE_CODE);
        if (found == null) {
            throw new IllegalStateException("缺少提示词模板：" + TEMPLATE_CODE);
        }
        return found;
    }

    /**
     * 清洗不可信输入：若简历里出现伪造的结束标记，替换掉，防止"提前关闭数据区"。
     */
    static String sanitize(String resumeText) {
        String text = resumeText == null ? "" : resumeText;
        return text.replace(END_MARKER, "...").replace(START_MARKER, "...");
    }
}
