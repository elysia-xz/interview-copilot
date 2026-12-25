package com.interviewcopilot.ai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.interviewcopilot.common.error.BusinessException;
import com.interviewcopilot.provider.dto.AggregatedModelResponse;
import com.interviewcopilot.provider.entity.AiProvider;
import com.interviewcopilot.provider.repository.AiModelMapper;
import com.interviewcopilot.provider.repository.AiProviderMapper;
import com.interviewcopilot.settings.SettingKeys;
import com.interviewcopilot.settings.SettingService;

/**
 * UT-AI-DEFAULT：解析任务的默认模型选择链（TASK-071 / TASK-072）。
 *
 * <p>覆盖：全局设置优先、完全未设置时回退到可用模型（优先 is_default），
 * 以及没有可用模型/仅部分设置/供应商缺失时的可读错误。
 */
class DefaultModelResolverTest {

    private SettingService settingService;
    private AiModelMapper modelMapper;
    private AiProviderMapper providerMapper;
    private DefaultModelResolver resolver;

    @BeforeEach
    void setUp() {
        settingService = mock(SettingService.class);
        modelMapper = mock(AiModelMapper.class);
        providerMapper = mock(AiProviderMapper.class);
        resolver = new DefaultModelResolver(settingService, modelMapper, providerMapper);
    }

    private static AggregatedModelResponse model(long id, long providerId, String modelKey, boolean isDefault) {
        return new AggregatedModelResponse(
                id, providerId, "p" + providerId, "供应商" + providerId, "OPENAI_COMPATIBLE",
                modelKey, modelKey, null, null, true, false, 0.7, isDefault, true, 0);
    }

    @Test
    void usesGlobalDefaultWhenBothKeysAreSet() {
        when(settingService.get(SettingKeys.AI_DEFAULT_PROVIDER_ID)).thenReturn("2");
        when(settingService.get(SettingKeys.AI_DEFAULT_MODEL_KEY)).thenReturn("deepseek-chat");
        when(providerMapper.findById(2L)).thenReturn(new AiProvider());

        DefaultModelResolver.ResolvedModel resolved = resolver.resolve();

        assertThat(resolved.providerId()).isEqualTo(2L);
        assertThat(resolved.modelKey()).isEqualTo("deepseek-chat");
    }

    @Test
    void fallsBackToModelMarkedDefaultWhenGlobalDefaultMissing() {
        when(settingService.get(SettingKeys.AI_DEFAULT_PROVIDER_ID)).thenReturn("");
        when(settingService.get(SettingKeys.AI_DEFAULT_MODEL_KEY)).thenReturn("");
        when(modelMapper.listAggregated(true)).thenReturn(List.of(
                model(1, 1, "first", false),
                model(2, 1, "marked-default", true)));

        DefaultModelResolver.ResolvedModel resolved = resolver.resolve();

        assertThat(resolved.providerId()).isEqualTo(1L);
        assertThat(resolved.modelKey()).isEqualTo("marked-default");
    }

    @Test
    void fallsBackToFirstEnabledModelWhenNoneMarkedDefault() {
        when(settingService.get(SettingKeys.AI_DEFAULT_PROVIDER_ID)).thenReturn("");
        when(settingService.get(SettingKeys.AI_DEFAULT_MODEL_KEY)).thenReturn("");
        when(modelMapper.listAggregated(true)).thenReturn(List.of(
                model(1, 1, "first-enabled", false),
                model(2, 2, "second-enabled", false)));

        assertThat(resolver.resolve().modelKey()).isEqualTo("first-enabled");
    }

    @Test
    void reportsActionableErrorWhenNoModelAvailable() {
        when(settingService.get(SettingKeys.AI_DEFAULT_PROVIDER_ID)).thenReturn("");
        when(settingService.get(SettingKeys.AI_DEFAULT_MODEL_KEY)).thenReturn("");
        when(modelMapper.listAggregated(true)).thenReturn(List.of());

        assertThatThrownBy(() -> resolver.resolve())
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("没有可用的 AI 模型");
    }

    @Test
    void reportsPartialSettingsWithoutFallingBack() {
        when(settingService.get(SettingKeys.AI_DEFAULT_PROVIDER_ID)).thenReturn("1");
        when(settingService.get(SettingKeys.AI_DEFAULT_MODEL_KEY)).thenReturn("");

        assertThatThrownBy(() -> resolver.resolve())
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("默认模型");

        when(settingService.get(SettingKeys.AI_DEFAULT_PROVIDER_ID)).thenReturn("");
        when(settingService.get(SettingKeys.AI_DEFAULT_MODEL_KEY)).thenReturn("m");

        assertThatThrownBy(() -> resolver.resolve())
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("默认供应商");
    }

    @Test
    void reportsMissingOrInvalidProvider() {
        when(settingService.get(SettingKeys.AI_DEFAULT_PROVIDER_ID)).thenReturn("abc");
        when(settingService.get(SettingKeys.AI_DEFAULT_MODEL_KEY)).thenReturn("m");
        assertThatThrownBy(() -> resolver.resolve())
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("默认供应商配置无效");

        when(settingService.get(SettingKeys.AI_DEFAULT_PROVIDER_ID)).thenReturn("999");
        when(providerMapper.findById(999L)).thenReturn(null);
        assertThatThrownBy(() -> resolver.resolve())
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("默认供应商不存在");
    }
}
