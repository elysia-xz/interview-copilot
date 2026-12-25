package com.interviewcopilot.evidence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

/** UT-EVID-007：五种回答模式（TASK-079）。 */
class AnswerModeTest {

    @Test
    void declaresExactlyFiveModesWithInstructions() {
        assertThat(AnswerMode.values()).hasSize(5);
        for (AnswerMode mode : AnswerMode.values()) {
            assertThat(mode.label()).isNotBlank();
            assertThat(mode.instruction()).isNotBlank();
            assertThat(mode.name()).isIn("CONCISE", "STANDARD", "DEEP", "STAR", "PRINCIPLE");
        }
    }

    @Test
    void onlyPrincipleModeForbidsPersonalExperience() {
        assertThat(AnswerMode.CONCISE.allowsPersonalExperience()).isTrue();
        assertThat(AnswerMode.STANDARD.allowsPersonalExperience()).isTrue();
        assertThat(AnswerMode.DEEP.allowsPersonalExperience()).isTrue();
        assertThat(AnswerMode.STAR.allowsPersonalExperience()).isTrue();
        assertThat(AnswerMode.PRINCIPLE.allowsPersonalExperience()).isFalse();
    }

    @Test
    void strictParseRejectsUnknownValueAndDefaultsBlankToStandard() {
        assertThat(AnswerMode.parse(null)).isEqualTo(AnswerMode.STANDARD);
        assertThat(AnswerMode.parse(" ")).isEqualTo(AnswerMode.STANDARD);
        assertThat(AnswerMode.parse("star")).isEqualTo(AnswerMode.STAR);
        assertThat(AnswerMode.parse(" PRINCIPLE ")).isEqualTo(AnswerMode.PRINCIPLE);
        assertThatThrownBy(() -> AnswerMode.parse("BRIEF"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("answerMode");
    }

    @Test
    void lenientFromOrDefaultFallsBackToStandard() {
        assertThat(AnswerMode.fromOrDefault(null)).isEqualTo(AnswerMode.STANDARD);
        assertThat(AnswerMode.fromOrDefault("unknown")).isEqualTo(AnswerMode.STANDARD);
        assertThat(AnswerMode.fromOrDefault("deep")).isEqualTo(AnswerMode.DEEP);
    }
}
