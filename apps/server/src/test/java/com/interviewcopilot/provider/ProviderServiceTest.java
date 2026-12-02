package com.interviewcopilot.provider;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

import com.interviewcopilot.common.error.BusinessException;
import com.interviewcopilot.common.error.ErrorCode;
import com.interviewcopilot.provider.dto.ProviderCreateRequest;
import com.interviewcopilot.provider.dto.ProviderResponse;
import com.interviewcopilot.provider.dto.ProviderUpdateRequest;
import com.interviewcopilot.security.credential.CredentialService;

/**
 * IT-PROV-001/002：创建 → 查询 → 更新（含 apiKey 覆盖）→ 删除全链路；
 * 级联删除模型、内置供应商删除后不重建。
 *
 * <p>使用 {@code @Transactional} 回滚 DB 变更；凭据在 {@link AfterEach} 显式清理
 * （CredMan 不受事务控制）。
 */
@SpringBootTest
@Transactional
class ProviderServiceTest {

    @Autowired
    private ProviderService providerService;

    @Autowired
    private CredentialService credentialService;

    @Autowired
    private JdbcTemplate jdbc;


    private String code;
    private Long createdId;

    @AfterEach
    void tearDown() {
        if (createdId != null) {
            try {
                providerService.delete(createdId);
            } catch (RuntimeException ignored) {
                // 事务已回滚或记录不存在
            }
            createdId = null;
        }
        try {
            credentialService.delete(code == null ? "unused" : code);
        } catch (RuntimeException ignored) {
            // 忽略
        }
    }

    private ProviderCreateRequest newRequest(String apiKey) {
        code = "it-" + UUID.randomUUID().toString().substring(0, 8);
        return new ProviderCreateRequest(
                code, "集成测试供应商", "OPENAI_COMPATIBLE",
                "https://llm.example.com/v1", apiKey,
                Map.of("X-Tenant", "team-a"), true, 100);
    }

    @Test
    void listReturnsFiveBuiltinProvidersWithoutSecrets() {
        List<ProviderResponse> items = providerService.list();

        assertThat(items).hasSizeGreaterThanOrEqualTo(5);
        assertThat(items).extracting(ProviderResponse::code)
                .contains("openai", "deepseek", "anthropic", "gemini", "openai-compatible");
        assertThat(items).allSatisfy(response -> {
            assertThat(response.hasCredential()).isFalse();
            assertThat(response.keyHint()).isNull();
        });
    }

    @Test
    void createWithApiKeyWritesCredentialAndHint() {
        ProviderResponse created = providerService.create(newRequest("sk-it-create-1234"));
        createdId = created.id();

        assertThat(created.code()).isEqualTo(code);
        assertThat(created.hasCredential()).isTrue();
        assertThat(created.keyHint()).isEqualTo("1234");
        assertThat(created.isBuiltin()).isFalse();
        assertThat(created.modelCount()).isZero();
        assertThat(created.extraHeaders()).containsEntry("X-Tenant", "team-a");

        // 凭据真实写入且可读出（明文只在服务内部使用）
        assertThat(credentialService.exists(code)).isTrue();
        assertThat(credentialService.load(code)).isEqualTo("sk-it-create-1234");

        // DB 记录只存 ref + hint
        Map<String, Object> row = jdbc.queryForMap(
                "SELECT credential_ref, key_hint FROM ai_provider WHERE id = ?", created.id());
        assertThat(row.get("credential_ref")).isEqualTo("wincred");
        assertThat(row.get("key_hint")).isEqualTo("1234");
    }

    @Test
    void createWithoutApiKeyHasNoCredential() {
        ProviderResponse created = providerService.create(newRequest(null));
        createdId = created.id();

        assertThat(created.hasCredential()).isFalse();
        assertThat(created.keyHint()).isNull();
        assertThat(credentialService.exists(code)).isFalse();
    }

    @Test
    void duplicateCodeReturnsConflict() {
        ProviderResponse created = providerService.create(newRequest(null));
        createdId = created.id();

        ProviderCreateRequest duplicate = new ProviderCreateRequest(
                code, "重复", "OPENAI_COMPATIBLE", "https://x.example.com", null, null, true, 0);

        assertThatThrownBy(() -> providerService.create(duplicate))
                .isInstanceOf(BusinessException.class)
                .satisfies(error -> assertThat(((BusinessException) error).code())
                        .isEqualTo(ErrorCode.COMMON_CONFLICT));
    }

    @Test
    void invalidProtocolRejected() {
        ProviderCreateRequest bad = new ProviderCreateRequest(
                "it-bad-" + UUID.randomUUID().toString().substring(0, 6),
                "x", "OPENAI", "https://x.example.com", null, null, true, 0);

        assertThatThrownBy(() -> providerService.create(bad))
                .isInstanceOf(BusinessException.class)
                .satisfies(error -> assertThat(((BusinessException) error).code())
                        .isEqualTo(ErrorCode.COMMON_VALIDATION_FAILED));
    }

    @Test
    void invalidBaseUrlRejected() {
        code = "it-url-" + UUID.randomUUID().toString().substring(0, 6);
        ProviderCreateRequest bad = new ProviderCreateRequest(
                code, "x", "ANTHROPIC", "not-a-url", null, null, true, 0);

        assertThatThrownBy(() -> providerService.create(bad))
                .isInstanceOf(BusinessException.class)
                .satisfies(error -> {
                    assertThat(((BusinessException) error).code())
                            .isEqualTo(ErrorCode.COMMON_VALIDATION_FAILED);
                    assertThat(String.valueOf(((BusinessException) error).details()))
                            .contains("baseUrl");
                });
    }

    @Test
    void updateReplacesCredentialAndHint() {
        ProviderResponse created = providerService.create(newRequest("sk-it-first-1111"));
        createdId = created.id();
        assertThat(created.keyHint()).isEqualTo("1111");

        ProviderResponse updated = providerService.update(
                created.id(),
                new ProviderUpdateRequest("新名称", null, null, "sk-it-second-2222", null, false, 50, null, null));

        assertThat(updated.name()).isEqualTo("新名称");
        assertThat(updated.keyHint()).isEqualTo("2222");
        assertThat(updated.hasCredential()).isTrue();
        assertThat(updated.enabled()).isFalse();
        assertThat(updated.sortOrder()).isEqualTo(50);
        assertThat(credentialService.load(code)).isEqualTo("sk-it-second-2222");
    }

    @Test
    void updateWithoutApiKeyKeepsCredential() {
        ProviderResponse created = providerService.create(newRequest("sk-it-keep-3333"));
        createdId = created.id();

        ProviderResponse updated = providerService.update(
                created.id(),
                new ProviderUpdateRequest("改名", null, "https://llm2.example.com/v1", null, null, true, null, null, null));

        assertThat(updated.name()).isEqualTo("改名");
        assertThat(updated.baseUrl()).isEqualTo("https://llm2.example.com/v1");
        assertThat(updated.keyHint()).isEqualTo("3333");
        assertThat(credentialService.load(code)).isEqualTo("sk-it-keep-3333");
    }

    @Test
    void updateRejectsCodeChange() {
        ProviderResponse created = providerService.create(newRequest(null));
        createdId = created.id();

        assertThatThrownBy(() -> providerService.update(
                created.id(),
                new ProviderUpdateRequest(null, null, null, null, null, null, null, "another-code", null)))
                .isInstanceOf(BusinessException.class)
                .satisfies(error -> {
                    assertThat(((BusinessException) error).code())
                            .isEqualTo(ErrorCode.COMMON_VALIDATION_FAILED);
                    assertThat(String.valueOf(((BusinessException) error).details())).contains("code");
                });
    }

    @Test
    void deleteRemovesRowAndCredential() {
        ProviderResponse created = providerService.create(newRequest("sk-it-delete-4444"));
        createdId = created.id();

        providerService.delete(created.id());

        assertThat(credentialService.exists(code)).isFalse();
        assertThat(providerService.list()).extracting(ProviderResponse::code).doesNotContain(code);
        createdId = null;
    }

    @Test
    void deleteCascadesModels() {
        ProviderResponse created = providerService.create(newRequest(null));
        createdId = created.id();

        jdbc.update("""
                INSERT INTO ai_model (provider_id, model_key, display_name, supports_stream, supports_reasoning,
                                      default_temperature, is_default, enabled, sort_order)
                VALUES (?, 'gpt-x', 'GPT X', 1, 0, 0.7, 0, 1, 0)
                """, created.id());
        assertThat(providerService.get(created.id()).modelCount()).isEqualTo(1);

        providerService.delete(created.id());

        Integer remaining = jdbc.queryForObject(
                "SELECT COUNT(*) FROM ai_model WHERE provider_id = ?", Integer.class, created.id());
        assertThat(remaining).isZero();
        createdId = null;
    }

    @Test
    void getMissingProviderReturnsNotFound() {
        assertThatThrownBy(() -> providerService.get(999_999))
                .isInstanceOf(BusinessException.class)
                .satisfies(error -> assertThat(((BusinessException) error).code())
                        .isEqualTo(ErrorCode.AI_PROVIDER_NOT_FOUND));
    }

    @Test
    void extraHeadersRejectAuthorizationEntries() {
        code = "it-hdr-" + UUID.randomUUID().toString().substring(0, 6);
        ProviderCreateRequest bad = new ProviderCreateRequest(
                code, "x", "OPENAI_COMPATIBLE", "https://x.example.com", null,
                Map.of("Authorization", "Bearer leak"), true, 0);

        assertThatThrownBy(() -> providerService.create(bad))
                .isInstanceOf(BusinessException.class)
                .satisfies(error -> assertThat(String.valueOf(((BusinessException) error).details()))
                        .contains("extraHeaders"));
    }
}
