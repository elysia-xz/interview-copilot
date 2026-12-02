package com.interviewcopilot.security.credential;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;

import com.interviewcopilot.common.error.BusinessException;
import com.interviewcopilot.common.error.ErrorCode;

/**
 * IT-CRED-001/002：在真实 Windows 凭据管理器上验证 save → load → delete 往返、
 * 幂等删除与"不存在 → CONFIG_KEY_UNAVAILABLE"。
 *
 * <p>隔离策略：每次使用带随机后缀的测试 code（{@code icp-test-<uuid>}），
 * 用例结束在 {@link AfterEach} 中删除，避免污染用户凭据库。
 * 非 Windows 环境自动跳过。
 */
@EnabledOnOs(OS.WINDOWS)
class WindowsCredentialManagerRealTest {

    private final WindowsCredentialManager manager = new WindowsCredentialManager();
    private String providerCode;

    @BeforeEach
    void setUp() {
        assumeTrue(
                manager.backend() == CredentialBackend.WINDOWS_CREDENTIAL_MANAGER,
                "当前环境 Windows 凭据管理器不可用，跳过实机集成测试");
        providerCode = "icp-test-" + UUID.randomUUID().toString().substring(0, 8);
    }

    @AfterEach
    void tearDown() {
        if (providerCode != null) {
            try {
                manager.delete(providerCode);
            } catch (RuntimeException ignored) {
                // 清理失败不影响用例结论
            }
        }
    }

    @Test
    void saveLoadDeleteRoundTrip() {
        String apiKey = "sk-integration-test-" + UUID.randomUUID();

        assertThat(manager.exists(providerCode)).isFalse();

        manager.save(providerCode, apiKey);
        assertThat(manager.exists(providerCode)).isTrue();
        assertThat(manager.load(providerCode)).isEqualTo(apiKey);

        // 覆盖写入
        String rotated = "sk-rotated-" + UUID.randomUUID();
        manager.save(providerCode, rotated);
        assertThat(manager.load(providerCode)).isEqualTo(rotated);

        manager.delete(providerCode);
        assertThat(manager.exists(providerCode)).isFalse();
    }

    @Test
    void loadMissingReturnsKeyUnavailable() {
        assertThatThrownBy(() -> manager.load(providerCode))
                .isInstanceOf(BusinessException.class)
                .satisfies(error -> assertThat(((BusinessException) error).code())
                        .isEqualTo(ErrorCode.CONFIG_KEY_UNAVAILABLE));
    }

    @Test
    void deleteMissingIsIdempotent() {
        // 连续两次删除都不应抛错
        manager.delete(providerCode);
        manager.delete(providerCode);
        assertThat(manager.exists(providerCode)).isFalse();
    }

    @Test
    void unicodeKeyRoundTrip() {
        String apiKey = "sk-测试-ключ-🔑-1234";
        manager.save(providerCode, apiKey);
        assertThat(manager.load(providerCode)).isEqualTo(apiKey);
    }

    /**
     * 直接读回 Windows 存储的原始 {@code CREDENTIALW}，断言结构字段与基线 §9.1 一致：
     * 类型=通用凭据(1)、持久化=本地计算机(2)、用户名固定、target 精确匹配。
     */
    @Test
    void rawCredentialStructureMatchesBaseline() {
        manager.save(providerCode, "sk-structure-check-1234");
        String target = MaskUtil.targetFor(providerCode);

        com.sun.jna.ptr.PointerByReference reference = new com.sun.jna.ptr.PointerByReference();
        boolean found = WinCredApi.INSTANCE.CredReadW(
                new com.sun.jna.WString(target), WinCredApi.CRED_TYPE_GENERIC, 0, reference);
        assertThat(found).as("凭据应存在于 Windows 凭据管理器").isTrue();

        com.sun.jna.Pointer pointer = reference.getValue();
        try {
            WinCredApi.Credential credential = new WinCredApi.Credential(pointer);
            assertThat(credential.type).isEqualTo(WinCredApi.CRED_TYPE_GENERIC);
            assertThat(credential.persist).isEqualTo(WinCredApi.CRED_PERSIST_LOCAL_MACHINE);
            assertThat(credential.targetName.toString()).isEqualTo(target);
            assertThat(credential.userName.toString()).isEqualTo("interview-copilot");
        } finally {
            WinCredApi.INSTANCE.CredFree(pointer);
        }
    }
}
