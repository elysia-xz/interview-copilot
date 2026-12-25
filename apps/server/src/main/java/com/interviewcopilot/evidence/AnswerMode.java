package com.interviewcopilot.evidence;

import java.util.Locale;

/**
 * 五种回答模式（TASK-079）。
 *
 * <ul>
 *   <li>CONCISE：简洁；</li>
 *   <li>STANDARD：标准（默认）；</li>
 *   <li>DEEP：深入；</li>
 *   <li>STAR：S/T/A/R 结构；</li>
 *   <li>PRINCIPLE：只讲通用原理，禁止第一人称个人经历陈述。</li>
 * </ul>
 *
 * <p>模式只影响“结构与长度/表达方式”，不能覆盖三区隔离、证据引用与防编造规则；
 * PRINCIPLE 模式额外禁止个人经历陈述（由 {@link AnswerVerifier} 在服务端兜底）。
 */
public enum AnswerMode {

    CONCISE("简洁",
            "简洁模式：先给一句话结论，再用 3–5 个要点或短段说明；总长度控制在约 300 字以内；不展开无关背景。"),

    STANDARD("标准",
            "标准模式：先给结论，再按 3–5 点展开（最多 5 点），每点给出必要解释或例子；总长度控制在约 800 字以内。"),

    DEEP("深入",
            "深入模式：按“结论 → 原理/机制 → 实践步骤 → 边界与取舍 → 可能的追问”展开，允许较长回答，但不要堆砌无关内容。"),

    STAR("STAR",
            "STAR 模式：必须按 S（Situation 情境）、T（Task 任务）、A（Action 行动）、R（Result 结果）四段组织，"
                    + "并在每段开头标注 S、T、A、R；只引用区1中的真实经历；缺少对应事实时明确说明并请求补充，不得编造。"),

    PRINCIPLE("原理",
            "原理模式：只讲通用原理、机制、步骤与取舍；禁止使用“我负责/我主导/我做过/我参与/我实现”等第一人称个人经历陈述；"
                    + "如果问题需要个人经历，先说明当前为原理模式，再给通用知识或补齐建议。");

    private final String label;
    private final String instruction;

    AnswerMode(String label, String instruction) {
        this.label = label;
        this.instruction = instruction;
    }

    public String label() {
        return label;
    }

    /** 注入提示词的模式约束（不含任何用户内容）。 */
    public String instruction() {
        return instruction;
    }

    /** 是否允许个人经历陈述；PRINCIPLE 禁止。 */
    public boolean allowsPersonalExperience() {
        return this != PRINCIPLE;
    }

    /**
     * 严格解析（供 API 入参校验使用）；空值返回默认 STANDARD，非法值抛
     * {@link IllegalArgumentException}。
     */
    public static AnswerMode parse(String raw) {
        if (raw == null || raw.isBlank()) {
            return STANDARD;
        }
        try {
            return AnswerMode.valueOf(raw.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException error) {
            throw new IllegalArgumentException("answerMode 非法：" + raw);
        }
    }

    /** 宽松解析（内部装配/兼容旧调用）：非法或空值回退 STANDARD。 */
    public static AnswerMode fromOrDefault(String raw) {
        if (raw == null || raw.isBlank()) {
            return STANDARD;
        }
        try {
            return AnswerMode.valueOf(raw.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException error) {
            return STANDARD;
        }
    }
}
