package com.interviewcopilot.provider;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

import com.interviewcopilot.common.error.BusinessException;
import com.interviewcopilot.common.error.ErrorCode;
import com.interviewcopilot.provider.dto.AggregatedModelResponse;
import com.interviewcopilot.provider.dto.ModelCreateRequest;
import com.interviewcopilot.provider.dto.ModelResponse;
import com.interviewcopilot.provider.dto.ModelUpdateRequest;
import com.interviewcopilot.provider.dto.ProviderCreateRequest;
import com.interviewcopilot.provider.dto.ProviderResponse;

/**
 * IT-MODEL-001：模型 CRUD 全链路、单默认语义、聚合过滤与供应商删除级联。
 */
@SpringBootTest
@Transactional
class ModelServiceTest {

    @Autowired
    private ModelService modelService;

    @Autowired
    private ProviderService providerService;

    @Autowired
    private JdbcTemplate jdbc;

    private long providerId;
    private String providerCode;

    @BeforeEach
    void setUp() {
        providerCode = "mdl-" + UUID.randomUUID().toString().substring(0, 8);
        ProviderResponse provider = providerService.create(new ProviderCreateRequest(
                providerCode, "模型测试供应商", "OPENAI_COMPATIBLE",
                "https://llm.example.com/v1", null, null, true, 500));
        providerId = provider.id();
    }

    @AfterEach
    void tearDown() {
        try {
            providerService.delete(providerId);
        } catch (RuntimeException ignored) {
            // 事务回滚或已删除
        }
    }

    private ModelCreateRequest createRequest(String modelKey, Boolean isDefault) {
        return new ModelCreateRequest(
                modelKey, modelKey.toUpperCase(), 32768, 4096,
                true, false, 0.7, isDefault, true, 10);
    }

    @Test
    void createModelPersistsFields() {
        ModelResponse created = modelService.create(providerId, createRequest("m-one", null));

        assertThat(created.id()).isPositive();
        assertThat(created.providerId()).isEqualTo(providerId);
        assertThat(created.modelKey()).isEqualTo("m-one");
        assertThat(created.displayName()).isEqualTo("M-ONE");
        assertThat(created.contextWindow()).isEqualTo(32768);
        assertThat(created.maxOutputTokens()).isEqualTo(4096);
        assertThat(created.supportsStream()).isTrue();
        assertThat(created.supportsReasoning()).isFalse();
        assertThat(created.defaultTemperature()).isEqualTo(0.7);
        assertThat(created.isDefault()).isFalse();
        assertThat(created.enabled()).isTrue();
    }

    @Test
    void duplicateModelKeyConflicts() {
        modelService.create(providerId, createRequest("m-dup", null));

        assertThatThrownBy(() -> modelService.create(providerId, createRequest("m-dup", null)))
                .isInstanceOf(BusinessException.class)
                .satisfies(error -> assertThat(((BusinessException) error).code())
                        .isEqualTo(ErrorCode.COMMON_CONFLICT));
    }

    @Test
    void unknownProviderReturnsNotFound() {
        assertThatThrownBy(() -> modelService.create(999_999, createRequest("m-x", null)))
                .isInstanceOf(BusinessException.class)
                .satisfies(error -> assertThat(((BusinessException) error).code())
                        .isEqualTo(ErrorCode.COMMON_NOT_FOUND));
    }

    @Test
    void onlyOneDefaultModelPerProvider() {
        ModelResponse first = modelService.create(providerId, createRequest("m-a", true));
        assertThat(first.isDefault()).isTrue();

        ModelResponse second = modelService.create(providerId, createRequest("m-b", true));
        assertThat(second.isDefault()).isTrue();

        List<ModelResponse> models = modelService.listByProvider(providerId);
        assertThat(models).filteredOn(ModelResponse::isDefault).hasSize(1);
        assertThat(models).filteredOn(ModelResponse::isDefault)
                .extracting(ModelResponse::modelKey).containsExactly("m-b");
    }

    @Test
    void updateSwitchesDefaultAndClearsPrevious() {
        ModelResponse first = modelService.create(providerId, createRequest("m-a", true));
        ModelResponse second = modelService.create(providerId, createRequest("m-b", false));

        modelService.update(second.id(),
                new ModelUpdateRequest(null, null, null, null, null, null, true, null, null, null, null));

        List<ModelResponse> models = modelService.listByProvider(providerId);
        assertThat(models).filteredOn(ModelResponse::isDefault).hasSize(1);
        assertThat(models).filteredOn(ModelResponse::isDefault)
                .extracting(ModelResponse::modelKey).containsExactly("m-b");
        assertThat(modelService.listByProvider(providerId))
                .filteredOn(m -> m.id() == first.id())
                .allSatisfy(m -> assertThat(m.isDefault()).isFalse());
    }

    @Test
    void updateFieldsTakeEffect() {
        ModelResponse created = modelService.create(providerId, createRequest("m-upd", null));

        ModelResponse updated = modelService.update(created.id(), new ModelUpdateRequest(
                "新展示名", 65536, 8192, false, true, 0.5, null, false, 20, null, null));

        assertThat(updated.displayName()).isEqualTo("新展示名");
        assertThat(updated.contextWindow()).isEqualTo(65536);
        assertThat(updated.maxOutputTokens()).isEqualTo(8192);
        assertThat(updated.supportsStream()).isFalse();
        assertThat(updated.supportsReasoning()).isTrue();
        assertThat(updated.defaultTemperature()).isEqualTo(0.5);
        assertThat(updated.enabled()).isFalse();
        assertThat(updated.sortOrder()).isEqualTo(20);
    }

    @Test
    void updateRejectsImmutableFields() {
        ModelResponse created = modelService.create(providerId, createRequest("m-imm", null));

        assertThatThrownBy(() -> modelService.update(created.id(),
                new ModelUpdateRequest(null, null, null, null, null, null, null, null, null, 2L, null)))
                .isInstanceOf(BusinessException.class)
                .satisfies(error -> assertThat(String.valueOf(((BusinessException) error).details()))
                        .contains("providerId"));

        assertThatThrownBy(() -> modelService.update(created.id(),
                new ModelUpdateRequest(null, null, null, null, null, null, null, null, null, null, "other-key")))
                .isInstanceOf(BusinessException.class)
                .satisfies(error -> assertThat(String.valueOf(((BusinessException) error).details()))
                        .contains("modelKey"));
    }

    @Test
    void temperatureOutOfRangeRejected() {
        ModelCreateRequest bad = new ModelCreateRequest(
                "m-temp", "温度越界", null, null, null, null, 2.5, null, null, null);

        assertThatThrownBy(() -> modelService.create(providerId, bad))
                .isInstanceOf(BusinessException.class)
                .satisfies(error -> assertThat(((BusinessException) error).code())
                        .isEqualTo(ErrorCode.COMMON_VALIDATION_FAILED));
    }

    @Test
    void deletingDefaultLeavesNoDefault() {
        ModelResponse first = modelService.create(providerId, createRequest("m-a", true));
        modelService.create(providerId, createRequest("m-b", false));

        modelService.delete(first.id());

        List<ModelResponse> models = modelService.listByProvider(providerId);
        assertThat(models).hasSize(1);
        assertThat(models).filteredOn(ModelResponse::isDefault).isEmpty();
    }

    @Test
    void deleteUnknownModelReturnsNotFound() {
        assertThatThrownBy(() -> modelService.delete(999_999))
                .isInstanceOf(BusinessException.class)
                .satisfies(error -> assertThat(((BusinessException) error).code())
                        .isEqualTo(ErrorCode.COMMON_NOT_FOUND));
    }

    @Test
    void aggregateEnabledOnlyFiltersDisabledModelsAndProviders() {
        ModelResponse enabled = modelService.create(providerId, createRequest("m-on", null));
        ModelResponse disabled = modelService.create(providerId,
                new ModelCreateRequest("m-off", "禁用模型", null, null, true, false, 0.7, null, false, 0));

        List<AggregatedModelResponse> all = modelService.listAggregated(false);
        assertThat(all).extracting(AggregatedModelResponse::id)
                .contains(enabled.id(), disabled.id());

        List<AggregatedModelResponse> onlyEnabled = modelService.listAggregated(true);
        assertThat(onlyEnabled).extracting(AggregatedModelResponse::id)
                .contains(enabled.id())
                .doesNotContain(disabled.id());

        // 聚合视图带供应商信息
        AggregatedModelResponse view = onlyEnabled.stream()
                .filter(m -> m.id() == enabled.id()).findFirst().orElseThrow();
        assertThat(view.providerCode()).isEqualTo(providerCode);
        assertThat(view.providerName()).isEqualTo("模型测试供应商");
        assertThat(view.protocol()).isEqualTo("OPENAI_COMPATIBLE");
    }

    @Test
    void disabledProviderModelsExcludedFromAggregate() {
        modelService.create(providerId, createRequest("m-hide", null));
        jdbc.update("UPDATE ai_provider SET enabled = 0 WHERE id = ?", providerId);

        assertThat(modelService.listAggregated(false))
                .extracting(AggregatedModelResponse::providerId)
                .doesNotContain(providerId);
    }

    @Test
    void providerDeletionCascadesModels() {
        modelService.create(providerId, createRequest("m-c1", null));
        modelService.create(providerId, createRequest("m-c2", null));

        providerService.delete(providerId);

        Integer remaining = jdbc.queryForObject(
                "SELECT COUNT(*) FROM ai_model WHERE provider_id = ?", Integer.class, providerId);
        assertThat(remaining).isZero();
    }
}
