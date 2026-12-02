package com.interviewcopilot.common.config;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

/** 验证 AppProperties 可通过属性覆盖（绑定正确性）。 */
@SpringBootTest(properties = {
        "app.ai.connect-timeout-ms=1234",
        "app.ai.max-retries=0",
        "app.chat.context-message-limit=7"
})
class AppPropertiesOverrideTest {

    @Autowired
    private AppProperties properties;

    @Test
    void overridesFromProperties() {
        assertThat(properties.getAi().getConnectTimeoutMs()).isEqualTo(1234);
        assertThat(properties.getAi().getMaxRetries()).isZero();
        assertThat(properties.getChat().getContextMessageLimit()).isEqualTo(7);
    }
}
