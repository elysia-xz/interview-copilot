package com.interviewcopilot.interview.dto;

import java.util.List;

/**
 * 候选人回答的四维判定（TASK-082 / ADR-024）。
 *
 * <p>**确定性**结果，不调用模型：用于决定“追问 / 纠偏 / 推进下一题”，不输出百分比或总分。
 *
 * @param verdict           CLEAR / VAGUE / WRONG
 * @param correctness       OK / CONTRADICTION / UNKNOWN（回答错误→纠偏）
 * @param depth             SHALLOW / ADEQUATE（深度）
 * @param authenticity      GROUNDED / UNVERIFIED / NOT_APPLICABLE（真实性/是否有证据支撑）
 * @param tradeoff          PRESENT / MISSING（是否提及取舍）
 * @param reason            可读原因（不编造内容）
 * @param referencedFactIds 冲突时引用的已确认事实 id（用于纠偏，不删除/不修改事实）
 */
public record AnswerAnalysis(
        String verdict,
        String correctness,
        String depth,
        String authenticity,
        String tradeoff,
        String reason,
        List<Long> referencedFactIds) {
}
