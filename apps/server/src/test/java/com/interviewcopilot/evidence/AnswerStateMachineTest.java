package com.interviewcopilot.evidence;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.junit.jupiter.api.Test;

import com.interviewcopilot.evidence.AnswerStateMachine.AnswerEvaluation;

/**
 * UT-EVID-004：回答状态机四态（TASK-077 / ADR-022）。
 *
 * <p>本测试只消费逐条 claim 的核验结果；语义核验本身由 TASK-078 提供。
 */
class AnswerStateMachineTest {

    private final AnswerStateMachine machine = new AnswerStateMachine();

    private static ClaimVerdict project(ClaimSupport support) {
        return new ClaimVerdict(ClaimKind.PROJECT, support);
    }

    private static ClaimVerdict general() {
        return new ClaimVerdict(ClaimKind.GENERAL, ClaimSupport.GENERAL);
    }

    @Test
    void allProjectClaimsSupportedIsSupported() {
        AnswerEvaluation evaluation = machine.evaluate(List.of(
                project(ClaimSupport.SUPPORTED),
                project(ClaimSupport.SUPPORTED),
                general()));

        assertThat(evaluation.status()).isEqualTo(AnswerStatus.SUPPORTED);
        assertThat(evaluation.projectClaims()).isEqualTo(2);
        assertThat(evaluation.supportedProjectClaims()).isEqualTo(2);
        assertThat(evaluation.partialProjectClaims()).isZero();
        assertThat(evaluation.unsupportedProjectClaims()).isZero();
        assertThat(evaluation.generalClaims()).isEqualTo(1);
    }

    @Test
    void anyStrippedProjectClaimMakesAnswerUnsupported() {
        AnswerEvaluation evaluation = machine.evaluate(List.of(
                project(ClaimSupport.SUPPORTED),
                project(ClaimSupport.UNSUPPORTED),
                general()));

        assertThat(evaluation.status()).isEqualTo(AnswerStatus.UNSUPPORTED);
        assertThat(evaluation.unsupportedProjectClaims()).isEqualTo(1);
        assertThat(evaluation.supportedProjectClaims()).isEqualTo(1);
    }

    @Test
    void partialProjectClaimMakesAnswerPartiallySupported() {
        AnswerEvaluation evaluation = machine.evaluate(List.of(
                project(ClaimSupport.SUPPORTED),
                project(ClaimSupport.PARTIAL),
                general()));

        assertThat(evaluation.status()).isEqualTo(AnswerStatus.PARTIALLY_SUPPORTED);
        assertThat(evaluation.partialProjectClaims()).isEqualTo(1);
        assertThat(evaluation.generalClaims()).isEqualTo(1);
    }

    @Test
    void noProjectClaimsIsGeneralKnowledge() {
        AnswerEvaluation evaluation = machine.evaluate(List.of(general(), general()));

        assertThat(evaluation.status()).isEqualTo(AnswerStatus.GENERAL_KNOWLEDGE);
        assertThat(evaluation.projectClaims()).isZero();
        assertThat(evaluation.generalClaims()).isEqualTo(2);
    }

    @Test
    void emptyOrNullClaimsIsGeneralKnowledge() {
        assertThat(machine.evaluate(List.of()).status()).isEqualTo(AnswerStatus.GENERAL_KNOWLEDGE);
        assertThat(machine.evaluate(null).status()).isEqualTo(AnswerStatus.GENERAL_KNOWLEDGE);
    }

    @Test
    void unverifiableProjectSupportIsNeverTreatedAsSupported() {
        // GENERAL/null 支持度出现在 PROJECT claim 上时：安全降级为部分支持，而不是放行
        assertThat(machine.evaluate(List.of(project(ClaimSupport.GENERAL))).status())
                .isEqualTo(AnswerStatus.PARTIALLY_SUPPORTED);
        assertThat(machine.evaluate(List.of(project(null))).status())
                .isEqualTo(AnswerStatus.PARTIALLY_SUPPORTED);
    }
}
