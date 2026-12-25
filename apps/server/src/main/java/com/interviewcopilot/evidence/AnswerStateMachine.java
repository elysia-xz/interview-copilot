package com.interviewcopilot.evidence;

import java.util.List;

import org.springframework.stereotype.Component;

/**
 * 回答状态机（TASK-077 / ADR-022）。
 *
 * <p>输入是事实核查器给出的逐条 claim 核验结果，输出四态之一：
 * <ul>
 *   <li>任一 PROJECT claim 为 UNSUPPORTED（C1/C2 被剥离）→ {@link AnswerStatus#UNSUPPORTED}；</li>
 *   <li>没有任何 PROJECT claim → {@link AnswerStatus#GENERAL_KNOWLEDGE}；</li>
 *   <li>存在 PROJECT claim 为 PARTIAL（或无法确认）→ {@link AnswerStatus#PARTIALLY_SUPPORTED}；</li>
 *   <li>全部 PROJECT claim 为 SUPPORTED → {@link AnswerStatus#SUPPORTED}。</li>
 * </ul>
 *
 * <p>本类不调用模型、不猜测语义；语义核验属 TASK-078，状态判定只消费其结果。
 * 未知/缺失的支持度不会被当作 SUPPORTED（安全默认：降级为部分支持）。
 */
@Component
public class AnswerStateMachine {

    /** 状态判定结果（含计数，便于 UI/审计展示）。 */
    public record AnswerEvaluation(
            AnswerStatus status,
            int projectClaims,
            int supportedProjectClaims,
            int partialProjectClaims,
            int unsupportedProjectClaims,
            int generalClaims) {
    }

    public AnswerEvaluation evaluate(List<ClaimVerdict> claims) {
        int projectClaims = 0;
        int supported = 0;
        int partial = 0;
        int unsupported = 0;
        int general = 0;

        if (claims != null) {
            for (ClaimVerdict claim : claims) {
                if (claim == null) {
                    continue;
                }
                if (claim.kind() != ClaimKind.PROJECT) {
                    if (claim.kind() == ClaimKind.GENERAL) {
                        general++;
                    }
                    continue;
                }
                projectClaims++;
                ClaimSupport support = claim.support();
                if (support == ClaimSupport.SUPPORTED) {
                    supported++;
                } else if (support == ClaimSupport.UNSUPPORTED) {
                    unsupported++;
                } else {
                    // PARTIAL / GENERAL / null：不可确定性验证，按降级处理
                    partial++;
                }
            }
        }

        AnswerStatus status;
        if (unsupported > 0) {
            status = AnswerStatus.UNSUPPORTED;
        } else if (projectClaims == 0) {
            status = AnswerStatus.GENERAL_KNOWLEDGE;
        } else if (partial > 0) {
            status = AnswerStatus.PARTIALLY_SUPPORTED;
        } else {
            status = AnswerStatus.SUPPORTED;
        }
        return new AnswerEvaluation(status, projectClaims, supported, partial, unsupported, general);
    }
}
