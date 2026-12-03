package com.interviewcopilot.ai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import com.interviewcopilot.ai.adapter.model.AiStreamEvent;
import com.interviewcopilot.ai.entity.AiCallLog;
import com.interviewcopilot.ai.repository.AiCallLogMapper;

/**
 * UT-SSE-003：用量记录与 {@code usage_estimated} 判定。
 */
class UsageRecorderTest {

    @Test
    void realUsageRecordsEstimatedZero() {
        AiCallLogMapper mapper = mock(AiCallLogMapper.class);
        UsageRecorder recorder = new UsageRecorder(mapper, new TokenEstimator());

        recorder.record("req-1", 12L, 35L, "deepseek", "deepseek-chat", "SUCCESS", 200, null,
                new AiStreamEvent.Usage(123, 45, false), 1234);

        ArgumentCaptor<AiCallLog> captor = ArgumentCaptor.forClass(AiCallLog.class);
        verify(mapper).insert(captor.capture());
        AiCallLog entry = captor.getValue();

        assertThat(entry.getPromptTokens()).isEqualTo(123);
        assertThat(entry.getCompletionTokens()).isEqualTo(45);
        assertThat(entry.getTotalTokens()).isEqualTo(168);
        assertThat(entry.getUsageEstimated()).isZero();
        assertThat(entry.getStatus()).isEqualTo("SUCCESS");
        assertThat(entry.getRequestId()).isEqualTo("req-1");
    }

    @Test
    void estimatedUsageRecordsEstimatedOne() {
        AiCallLogMapper mapper = mock(AiCallLogMapper.class);
        UsageRecorder recorder = new UsageRecorder(mapper, new TokenEstimator());

        AiStreamEvent.Usage estimated = recorder.estimate("abcd", "abcdefgh");
        recorder.record("req-2", 1L, 2L, "openai", "gpt-4o", "SUCCESS", 200, null, estimated, 10);

        ArgumentCaptor<AiCallLog> captor = ArgumentCaptor.forClass(AiCallLog.class);
        verify(mapper).insert(captor.capture());
        AiCallLog entry = captor.getValue();

        assertThat(entry.getUsageEstimated()).isEqualTo(1);
        assertThat(entry.getPromptTokens()).isEqualTo(1);   // ceil(4/4)
        assertThat(entry.getCompletionTokens()).isEqualTo(2); // ceil(8/4)
    }

    @Test
    void nullUsageFallsBackToZeroEstimated() {
        AiCallLogMapper mapper = mock(AiCallLogMapper.class);
        UsageRecorder recorder = new UsageRecorder(mapper, new TokenEstimator());

        recorder.record("req-3", null, null, null, null, "FAILED", null, "AI_PROVIDER_TIMEOUT", null, 5);

        ArgumentCaptor<AiCallLog> captor = ArgumentCaptor.forClass(AiCallLog.class);
        verify(mapper).insert(captor.capture());
        AiCallLog entry = captor.getValue();

        assertThat(entry.getPromptTokens()).isZero();
        assertThat(entry.getCompletionTokens()).isZero();
        assertThat(entry.getUsageEstimated()).isEqualTo(1);
        assertThat(entry.getErrorCode()).isEqualTo("AI_PROVIDER_TIMEOUT");
        assertThat(entry.getStatus()).isEqualTo("FAILED");
    }

    @Test
    void insertFailureDoesNotPropagate() {
        AiCallLogMapper mapper = mock(AiCallLogMapper.class);
        org.mockito.Mockito.when(mapper.insert(any())).thenThrow(new RuntimeException("db busy"));
        UsageRecorder recorder = new UsageRecorder(mapper, new TokenEstimator());

        // 日志失败不应影响用户已看到的回答
        recorder.record("req-4", 1L, 1L, "p", "m", "SUCCESS", 200, null,
                new AiStreamEvent.Usage(1, 1, false), 1);
    }

    @Test
    void latencyIsNonNegative() {
        AiCallLogMapper mapper = mock(AiCallLogMapper.class);
        UsageRecorder recorder = new UsageRecorder(mapper, new TokenEstimator());

        recorder.record("req-5", null, null, null, null, "SUCCESS", 200, null, null, -100);

        ArgumentCaptor<AiCallLog> captor = ArgumentCaptor.forClass(AiCallLog.class);
        verify(mapper).insert(captor.capture());
        assertThat(captor.getValue().getLatencyMs()).isZero();
    }
}
