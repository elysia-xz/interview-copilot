package com.interviewcopilot.common.config;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

/** 验证 AppProperties 从 application.yml 绑定的基线默认值。 */
@SpringBootTest
class AppPropertiesDefaultsTest {

    @Autowired
    private AppProperties properties;

    @Test
    void bindsBaselineDefaults() {
        assertThat(properties.getVersion()).isEqualTo("0.1.0");
        assertThat(properties.getAi().getConnectTimeoutMs()).isEqualTo(10_000);
        assertThat(properties.getAi().getFirstByteTimeoutMs()).isEqualTo(30_000);
        assertThat(properties.getAi().getIdleTimeoutMs()).isEqualTo(60_000);
        assertThat(properties.getAi().getTotalTimeoutMs()).isEqualTo(300_000);
        assertThat(properties.getAi().getMaxRetries()).isEqualTo(2);
        assertThat(properties.getChat().getContextMessageLimit()).isEqualTo(20);
    }
}
