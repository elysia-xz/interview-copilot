package com.interviewcopilot.health;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;

import com.interviewcopilot.common.api.ApiResponse;

/**
 * IT-DB-006：数据库故障注入时 health 仍返回 HTTP 200 且 {@code db=DOWN}（API.md §5.1）。
 */
class HealthControllerDownTest {

    @Test
    void dbDownWhenProbeFails() {
        JdbcTemplate failing = mock(JdbcTemplate.class);
        when(failing.queryForObject(anyString(), org.mockito.ArgumentMatchers.eq(Integer.class)))
                .thenThrow(new org.springframework.jdbc.CannotGetJdbcConnectionException("boom"));

        HealthController controller = new HealthController(failing, new com.interviewcopilot.evidence.FtsSupport(failing), "0.1.0");
        ApiResponse<HealthController.HealthResponse> response = controller.health();

        assertThat(response.success()).isTrue();
        assertThat(response.data().status()).isEqualTo("UP");
        assertThat(response.data().db()).isEqualTo("DOWN");
        assertThat(response.data().version()).isEqualTo("0.1.0");
    }

    @Test
    void dbUpWhenProbeSucceeds() {
        JdbcTemplate ok = mock(JdbcTemplate.class);
        when(ok.queryForObject(anyString(), org.mockito.ArgumentMatchers.eq(Integer.class))).thenReturn(1);

        ApiResponse<HealthController.HealthResponse> response = new HealthController(ok, new com.interviewcopilot.evidence.FtsSupport(ok), "0.1.0").health();

        assertThat(response.data().db()).isEqualTo("UP");
    }
}
