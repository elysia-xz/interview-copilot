package com.interviewcopilot.provider;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

import com.interviewcopilot.common.error.BusinessException;
import com.interviewcopilot.common.error.ErrorCode;
import com.interviewcopilot.provider.dto.ModelResponse;
import com.interviewcopilot.provider.dto.ModelSyncResult;
import com.interviewcopilot.provider.dto.ProviderCreateRequest;
import com.interviewcopilot.provider.dto.ProviderResponse;
import com.interviewcopilot.provider.spi.RemoteModelDiscovery;
import com.interviewcopilot.provider.spi.RemoteModelInfo;
import com.interviewcopilot.security.credential.CredentialService;

/**
 * IT-MODEL-002：同步 upsert 计数、只增不删、默认模型规则与失败回滚（桩上游）。
 */
@SpringBootTest
@Transactional
class ModelSyncTest {

    @MockBean
    private RemoteModelDiscovery discovery;

    @Autowired
    private ModelService modelService;

    @Autowired
    private ProviderService providerService;

    @Autowired
    private CredentialService credentialService;

    @Autowired
    private JdbcTemplate jdbc;

    private long providerId;
    private String providerCode;

    @BeforeEach
    void setUp() {
        providerCode = "sync-" + UUID.randomUUID().toString().substring(0, 8);
        ProviderResponse provider = providerService.create(new ProviderCreateRequest(
                providerCode, "同步测试供应商", "OPENAI_COMPATIBLE",
                "https://llm.example.com/v1", "sk-sync-key-1234", null, true, 600));
        providerId = provider.id();
    }

    private static RemoteModelInfo model(String key, String name) {
        return new RemoteModelInfo(key, name, null, null);
    }

    @Test
    void firstSyncImportsAllAndFirstBecomesDefault() {
        when(discovery.listModels(anyLong())).thenReturn(List.of(
                model("deepseek-chat", "DeepSeek Chat"),
                model("deepseek-reasoner", "DeepSeek Reasoner")));

        ModelSyncResult result = modelService.sync(providerId);

        assertThat(result.imported()).isEqualTo(2);
        assertThat(result.updated()).isZero();
        assertThat(result.items()).hasSize(2);
        assertThat(result.items()).extracting(ModelResponse::modelKey)
                .containsExactly("deepseek-chat", "deepseek-reasoner");
        assertThat(result.items()).filteredOn(ModelResponse::isDefault).hasSize(1);
        assertThat(result.items()).allSatisfy(item -> {
            assertThat(item.supportsStream()).isTrue();
            assertThat(item.supportsReasoning()).isFalse();
            assertThat(item.defaultTemperature()).isEqualTo(0.7);
            assertThat(item.enabled()).isTrue();
        });
    }

    @Test
    void secondSyncImportsNothingAndUpdatesOnlyChangedNames() {
        when(discovery.listModels(anyLong())).thenReturn(List.of(
                model("deepseek-chat", "DeepSeek Chat"),
                model("deepseek-reasoner", "DeepSeek Reasoner")));
        modelService.sync(providerId);

        // 第二次：一个改名（算 updated），一个不变
        when(discovery.listModels(anyLong())).thenReturn(List.of(
                model("deepseek-chat", "DeepSeek Chat 新版"),
                model("deepseek-reasoner", "DeepSeek Reasoner")));

        ModelSyncResult second = modelService.sync(providerId);

        assertThat(second.imported()).isZero();
        assertThat(second.updated()).isEqualTo(1);
        assertThat(second.items()).extracting(ModelResponse::displayName)
                .contains("DeepSeek Chat 新版");
    }

    @Test
    void syncKeepsUserSettingsAndNeverDeletesLocalModels() {
        when(discovery.listModels(anyLong())).thenReturn(List.of(model("m-keep", "M Keep")));
        ModelSyncResult first = modelService.sync(providerId);
        long modelId = first.items().get(0).id();

        // 用户关闭该模型并改温度
        modelService.update(modelId, new com.interviewcopilot.provider.dto.ModelUpdateRequest(
                null, null, null, null, null, 0.3, null, false, null, null, null));

        // 远端只返回另一个模型（m-keep 在远端"消失"）
        when(discovery.listModels(anyLong())).thenReturn(List.of(model("m-new", "M New")));
        ModelSyncResult second = modelService.sync(providerId);

        assertThat(second.imported()).isEqualTo(1);
        List<ModelResponse> all = modelService.listByProvider(providerId);
        assertThat(all).extracting(ModelResponse::modelKey).contains("m-keep", "m-new");

        ModelResponse kept = all.stream().filter(m -> m.modelKey().equals("m-keep")).findFirst().orElseThrow();
        assertThat(kept.enabled()).as("用户禁用的模型不应被同步重新启用").isFalse();
        assertThat(kept.defaultTemperature()).isEqualTo(0.3);
    }

    @Test
    void syncWithoutCredentialRejected() {
        String code = "nokey-" + UUID.randomUUID().toString().substring(0, 8);
        ProviderResponse provider = providerService.create(new ProviderCreateRequest(
                code, "无 Key 供应商", "OPENAI_COMPATIBLE", "https://x.example.com", null, null, true, 0));

        assertThatThrownBy(() -> modelService.sync(provider.id()))
                .isInstanceOf(BusinessException.class)
                .satisfies(error -> assertThat(((BusinessException) error).code())
                        .isEqualTo(ErrorCode.CONFIG_KEY_UNAVAILABLE));

        credentialService.delete(code);
    }

    @Test
    void syncOnDisabledProviderRejected() {
        jdbc.update("UPDATE ai_provider SET enabled = 0 WHERE id = ?", providerId);

        assertThatThrownBy(() -> modelService.sync(providerId))
                .isInstanceOf(BusinessException.class)
                .satisfies(error -> assertThat(((BusinessException) error).code())
                        .isEqualTo(ErrorCode.AI_PROVIDER_DISABLED));
    }

    @Test
    void syncFailureRollsBackWholeBatch() {
        when(discovery.listModels(anyLong())).thenReturn(List.of(model("m-part-1", "P1")));
        modelService.sync(providerId);
        int before = modelService.listByProvider(providerId).size();

        // 上游 401 → 适配器抛 AI_PROVIDER_AUTH_FAILED
        when(discovery.listModels(anyLong())).thenThrow(
                new BusinessException(ErrorCode.AI_PROVIDER_AUTH_FAILED, "上游鉴权失败"));

        assertThatThrownBy(() -> modelService.sync(providerId))
                .isInstanceOf(BusinessException.class)
                .satisfies(error -> assertThat(((BusinessException) error).code())
                        .isEqualTo(ErrorCode.AI_PROVIDER_AUTH_FAILED));

        assertThat(modelService.listByProvider(providerId)).hasSize(before);
    }

    @Test
    void unparsableUpstreamMapsToBadResponse() {
        when(discovery.listModels(anyLong())).thenThrow(
                new BusinessException(ErrorCode.AI_PROVIDER_BAD_RESPONSE, "无法解析模型列表"));

        assertThatThrownBy(() -> modelService.sync(providerId))
                .isInstanceOf(BusinessException.class)
                .satisfies(error -> assertThat(((BusinessException) error).code())
                        .isEqualTo(ErrorCode.AI_PROVIDER_BAD_RESPONSE));
    }
}
