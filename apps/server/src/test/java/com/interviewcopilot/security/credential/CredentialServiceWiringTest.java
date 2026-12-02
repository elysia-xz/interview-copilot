package com.interviewcopilot.security.credential;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

/**
 * 装配验证：{@link CredentialService} 作为 Spring Bean 可被后续任务（TASK-017）注入，
 * 且通过 Bean 走通 save → load → delete（真机 CredMan）。
 */
@SpringBootTest
@EnabledOnOs(OS.WINDOWS)
class CredentialServiceWiringTest {

    @Autowired
    private CredentialService credentialService;

    private String providerCode;

    @AfterEach
    void tearDown() {
        if (providerCode != null) {
            credentialService.delete(providerCode);
        }
    }

    @Test
    void beanIsInjectedWithWindowsBackend() {
        assertThat(credentialService).isNotNull();
        assertThat(credentialService.backend())
                .isIn(CredentialBackend.WINDOWS_CREDENTIAL_MANAGER, CredentialBackend.UNAVAILABLE);
    }

    @Test
    void roundTripThroughSpringBean() {
        providerCode = "icp-wire-" + UUID.randomUUID().toString().substring(0, 8);
        String apiKey = "sk-wiring-check-" + UUID.randomUUID();

        credentialService.save(providerCode, apiKey);
        assertThat(credentialService.load(providerCode)).isEqualTo(apiKey);
        credentialService.delete(providerCode);
        assertThat(credentialService.exists(providerCode)).isFalse();
    }
}
