package com.interviewcopilot.ai;

import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import com.interviewcopilot.common.error.BusinessException;
import com.interviewcopilot.common.error.ErrorCode;
import com.interviewcopilot.provider.dto.AggregatedModelResponse;
import com.interviewcopilot.provider.entity.AiProvider;
import com.interviewcopilot.provider.repository.AiModelMapper;
import com.interviewcopilot.provider.repository.AiProviderMapper;
import com.interviewcopilot.settings.SettingKeys;
import com.interviewcopilot.settings.SettingService;

/**
 * 解析类后台任务（简历/ JD）使用的默认模型选择（TASK-071 / TASK-072）。
 *
 * <p>选择链与设计一致（AI-INTEGRATION §13.4）：
 * <ol>
 *   <li>全局设置 {@code ai.defaultProviderId} + {@code ai.defaultModelKey}（两者均已设置时优先）；</li>
 *   <li>未设置全局默认时，回退到第一个可用模型（优先 {@code is_default=1}，其次启用供应商
 *       与启用模型按 sort_order 的首个）。与问答页的 {@code resolvedDefault} 行为一致。</li>
 * </ol>
 *
 * <p>**不**在解析时回写设置：回退只影响本次调用，避免后台任务偷偷改变用户配置。
 * 若既无全局默认、又没有任何启用模型，抛出 {@code AI_PROVIDER_NOT_FOUND}。
 */
@Component
public class DefaultModelResolver {

    private static final Logger log = LoggerFactory.getLogger(DefaultModelResolver.class);

    private final SettingService settingService;
    private final AiModelMapper modelMapper;
    private final AiProviderMapper providerMapper;

    public DefaultModelResolver(
            SettingService settingService, AiModelMapper modelMapper, AiProviderMapper providerMapper) {
        this.settingService = settingService;
        this.modelMapper = modelMapper;
        this.providerMapper = providerMapper;
    }

    /** 选中结果（provider + modelKey）。 */
    public record ResolvedModel(long providerId, String modelKey) {
    }

    /** 选择本次解析调用使用的模型。 */
    public ResolvedModel resolve() {
        String providerValue = settingService.get(SettingKeys.AI_DEFAULT_PROVIDER_ID);
        String modelValue = settingService.get(SettingKeys.AI_DEFAULT_MODEL_KEY);
        boolean providerMissing = providerValue == null || providerValue.isBlank();
        boolean modelMissing = modelValue == null || modelValue.isBlank();

        if (!providerMissing && !modelMissing) {
            long providerId;
            try {
                providerId = Long.parseLong(providerValue.trim());
            } catch (NumberFormatException error) {
                throw new BusinessException(ErrorCode.AI_PROVIDER_NOT_FOUND, "默认供应商配置无效");
            }
            AiProvider provider = providerMapper.findById(providerId);
            if (provider == null) {
                throw new BusinessException(ErrorCode.AI_PROVIDER_NOT_FOUND, "默认供应商不存在，请重新配置");
            }
            return new ResolvedModel(providerId, modelValue.trim());
        }

        if (providerMissing && modelMissing) {
            // 完全未设置全局默认：与问答页一致，回退到首个可用模型。
            return fallbackToAvailableModel();
        }
        if (providerMissing) {
            throw new BusinessException(ErrorCode.AI_PROVIDER_NOT_FOUND,
                    "尚未设置默认供应商，请先在「供应商」页配置");
        }
        throw new BusinessException(ErrorCode.AI_PROVIDER_NOT_FOUND,
                "尚未设置默认模型，请先在「供应商」页同步模型并设为默认");
    }

    private ResolvedModel fallbackToAvailableModel() {
        List<AggregatedModelResponse> available = modelMapper.listAggregated(true);
        if (available.isEmpty()) {
            throw new BusinessException(ErrorCode.AI_PROVIDER_NOT_FOUND,
                    "尚未设置默认供应商/默认模型，且没有可用的 AI 模型，请先在「供应商」页配置并启用模型");
        }
        AggregatedModelResponse chosen = available.stream()
                .filter(AggregatedModelResponse::isDefault)
                .findFirst()
                .orElse(available.get(0));
        log.info("no global default model; falling back to providerId={} modelKey={}",
                chosen.providerId(), chosen.modelKey());
        return new ResolvedModel(chosen.providerId(), chosen.modelKey());
    }
}
