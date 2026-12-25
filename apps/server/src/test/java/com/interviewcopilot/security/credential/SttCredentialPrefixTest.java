package com.interviewcopilot.security.credential;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.file.Path;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.interviewcopilot.support.StubCredentialService;

/**
 * UT-CRED-STT-001：STT 凭据前缀隔离（TASK-084 / ADR-025 / ADR-026 P-06）。
 */
class SttCredentialPrefixTest {

    @Test
    void sttTargetUsesDedicatedPrefixSeparateFromAiProvider() {
        String ai = MaskUtil.targetFor("openai");
        String stt = MaskUtil.sttTargetFor("openai");

        assertThat(ai).isEqualTo("InterviewCopilot:ai-provider:openai");
        assertThat(stt).isEqualTo("InterviewCopilot:stt-provider:openai");
        assertThat(stt).startsWith(MaskUtil.STT_TARGET_PREFIX);
        assertThat(stt).doesNotStartWith(MaskUtil.TARGET_PREFIX);
        assertThat(MaskUtil.isValidProviderCode("openai")).isTrue();
        assertThatThrownBy(() -> MaskUtil.sttTargetFor("Bad Code"))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void dpapiFallbackAcceptsBothPrefixesAndUsesSeparateFiles(@TempDir Path dir) {
        DpapiFallback store = new DpapiFallback(dir);

        assertThat(DpapiFallback.extractProviderCode(MaskUtil.targetFor("same-code")))
                .isEqualTo("same-code");
        assertThat(DpapiFallback.extractProviderCode(MaskUtil.sttTargetFor("same-code")))
                .isEqualTo("same-code");
        assertThatThrownBy(() -> DpapiFallback.extractProviderCode("Other:prefix:x"))
                .isInstanceOf(IllegalArgumentException.class);

        Path aiFile = store.fileFor("same-code");
        Path sttFile = store.sttFileFor("same-code");
        assertThat(aiFile).isNotEqualTo(sttFile);
        assertThat(sttFile.getParent().getFileName().toString()).isEqualTo("stt");
        assertThat(store.sttFileFor("same-code")).isEqualTo(dir.resolve("stt").resolve("same-code.bin"));
    }

    @Test
    void stubIsolatesSameCodeBetweenAiAndSttScopes() {
        StubCredentialService credentials = new StubCredentialService();
        credentials.save("shared-code", "sk-ai-secret-12345678");
        credentials.saveStt("shared-code", "sk-stt-secret-87654321");

        assertThat(credentials.exists("shared-code")).isTrue();
        assertThat(credentials.existsStt("shared-code")).isTrue();
        assertThat(credentials.load("shared-code")).isEqualTo("sk-ai-secret-12345678");
        assertThat(credentials.loadStt("shared-code")).isEqualTo("sk-stt-secret-87654321");

        credentials.deleteStt("shared-code");
        assertThat(credentials.existsStt("shared-code")).isFalse();
        assertThat(credentials.exists("shared-code")).isTrue();
        assertThat(credentials.load("shared-code")).isEqualTo("sk-ai-secret-12345678");

        credentials.saveStt("shared-code", "sk-new-stt-secret-00001111");
        credentials.delete("shared-code");
        assertThat(credentials.exists("shared-code")).isFalse();
        assertThat(credentials.existsStt("shared-code")).isTrue();
        assertThat(credentials.loadStt("shared-code")).isEqualTo("sk-new-stt-secret-00001111");
    }
}
