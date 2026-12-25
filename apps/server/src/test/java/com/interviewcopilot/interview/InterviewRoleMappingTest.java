package com.interviewcopilot.interview;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

/**
 * UT-INTV-001：双角色映射与 V0.2 枚举约束（TASK-081 / ADR-024）。
 *
 * <p>核心：`chat_message.role` 只是 Chat API 视角；四个组合的 UI 标签必须由 `user_role` 反推。
 */
class InterviewRoleMappingTest {

    @Test
    void roleMappingCoversBothRolesAndBothMessageRoles() {
        assertThat(UserRole.CANDIDATE.labelFor("user")).isEqualTo("我（候选人）");
        assertThat(UserRole.CANDIDATE.labelFor("assistant")).isEqualTo("AI 面试官");
        assertThat(UserRole.INTERVIEWER.labelFor("user")).isEqualTo("我（面试官）");
        assertThat(UserRole.INTERVIEWER.labelFor("assistant")).isEqualTo("AI（模拟我）");

        assertThat(UserRole.CANDIDATE.userLabel()).isEqualTo("我（候选人）");
        assertThat(UserRole.CANDIDATE.assistantLabel()).isEqualTo("AI 面试官");
        assertThat(UserRole.INTERVIEWER.userLabel()).isEqualTo("我（面试官）");
        assertThat(UserRole.INTERVIEWER.assistantLabel()).isEqualTo("AI（模拟我）");
    }

    @Test
    void unknownChatRoleIsRejectedInsteadOfGuessed() {
        assertThatThrownBy(() -> UserRole.CANDIDATE.labelFor("system"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("role");
    }

    @Test
    void userRoleParsesStrictlyAndDefaultsToCandidate() {
        assertThat(UserRole.parse(null)).isEqualTo(UserRole.CANDIDATE);
        assertThat(UserRole.parse(" ")).isEqualTo(UserRole.CANDIDATE);
        assertThat(UserRole.parse("candidate")).isEqualTo(UserRole.CANDIDATE);
        assertThat(UserRole.parse(" INTERVIEWER ")).isEqualTo(UserRole.INTERVIEWER);
        assertThatThrownBy(() -> UserRole.parse("BOTH"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("CANDIDATE");
    }

    @Test
    void aiPersonaOnlyAllowsSelfAndRejectsIdeal() {
        assertThat(AiPersona.parse(null)).isEqualTo(AiPersona.SELF);
        assertThat(AiPersona.parse("self")).isEqualTo(AiPersona.SELF);
        assertThatThrownBy(() -> AiPersona.parse("IDEAL"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("SELF")
                .hasMessageContaining("IDEAL");
        assertThat(AiPersona.values()).containsExactly(AiPersona.SELF);
    }

    @Test
    void transcriptRetentionDefaultsToDiscard() {
        assertThat(TranscriptRetention.parse(null)).isEqualTo(TranscriptRetention.DISCARD);
        assertThat(TranscriptRetention.parse("save")).isEqualTo(TranscriptRetention.SAVE);
        assertThat(TranscriptRetention.parse("discard")).isEqualTo(TranscriptRetention.DISCARD);
        assertThatThrownBy(() -> TranscriptRetention.parse("KEEP"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("DISCARD");
    }

    @Test
    void interviewModeMapsToChatSceneAndDefaultsToMockInterview() {
        assertThat(InterviewMode.parse(null)).isEqualTo(InterviewMode.MOCK_INTERVIEW);
        assertThat(InterviewMode.MOCK_INTERVIEW.chatScene()).isEqualTo("MOCK_INTERVIEW");
        assertThat(InterviewMode.LIVE_ASSIST.chatScene()).isEqualTo("QA");
        assertThatThrownBy(() -> InterviewMode.parse("OTHER"))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void difficultyIsOptionalAndStrict() {
        assertThat(InterviewDifficulty.parse(null)).isNull();
        assertThat(InterviewDifficulty.parse(" ")).isNull();
        assertThat(InterviewDifficulty.parse("senior")).isEqualTo(InterviewDifficulty.SENIOR);
        assertThatThrownBy(() -> InterviewDifficulty.parse("EXPERT"))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
