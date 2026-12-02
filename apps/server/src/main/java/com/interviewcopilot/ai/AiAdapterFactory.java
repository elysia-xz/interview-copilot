package com.interviewcopilot.ai;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.interviewcopilot.ai.adapter.AiProtocolAdapter;
import com.interviewcopilot.ai.adapter.ProviderProtocol;
import com.interviewcopilot.ai.adapter.model.ProviderRuntimeConfig;
import com.interviewcopilot.common.error.BusinessException;
import com.interviewcopilot.common.error.ErrorCode;
import com.interviewcopilot.provider.entity.AiModel;
import com.interviewcopilot.provider.entity.AiProvider;
import com.interviewcopilot.provider.repository.AiModelMapper;
import com.interviewcopilot.provider.repository.AiProviderMapper;
import com.interviewcopilot.security.credential.CredentialService;

/**
 * 适配器工厂与运行时配置装配（TASK-019）。
 *
 * <p>职责：
 * <ol>
 *   <li>按 {@link ProviderProtocol} 选择 {@link AiProtocolAdapter}（Spring 注入全部实现）；</li>
 *   <li>从 DB 读取供应商/模型，从 {@link CredentialService} **按需解密** Key，组装
 *       {@link ProviderRuntimeConfig}；</li>
 *   <li>**不缓存明文 Key**：每次装配都重新读取（本地 CredMan 读取开销极小），
 *       从根上避免"明文常驻内存超过 5 分钟"的风险（基线 §8 允许缓存，此处选择更保守）。</li>
 * </ol>
 */
@Component
public class AiAdapterFactory {

    private static final Logger log = LoggerFactory.getLogger(AiAdapterFactory.class);

    private final Map<ProviderProtocol, AiProtocolAdapter> adapters =
            new EnumMap<>(ProviderProtocol.class);
    private final AiProviderMapper providerMapper;
    private final AiModelMapper modelMapper;
    private final CredentialService credentialService;
    private final ObjectMapper objectMapper;

    public AiAdapterFactory(
            List<AiProtocolAdapter> availableAdapters,
            AiProviderMapper providerMapper,
            AiModelMapper modelMapper,
            CredentialService credentialService,
            ObjectMapper objectMapper) {
        this.providerMapper = providerMapper;
        this.modelMapper = modelMapper;
        this.credentialService = credentialService;
        this.objectMapper = objectMapper;
        for (AiProtocolAdapter adapter : availableAdapters) {
            adapters.put(adapter.protocol(), adapter);
        }
        log.info("ai adapters registered: {}", adapters.keySet());
    }

    /**
     * 按协议取适配器。
     *
     * @throws BusinessException 未知/未实现的协议 → {@code AI_PROVIDER_BAD_RESPONSE}
     */
    public AiProtocolAdapter adapterFor(ProviderProtocol protocol) {
        AiProtocolAdapter adapter = protocol == null ? null : adapters.get(protocol);
        if (adapter == null) {
            log.warn("no adapter registered for protocol={}", protocol);
            throw new BusinessException(
                    ErrorCode.AI_PROVIDER_BAD_RESPONSE,
                    "暂不支持该供应商协议（适配器尚未接入）");
        }
        return adapter;
    }

    /** 已注册的协议集合（诊断）。 */
    public java.util.Set<ProviderProtocol> registeredProtocols() {
        return java.util.Set.copyOf(adapters.keySet());
    }

    /**
     * 装配运行时配置。
     *
     * @throws BusinessException 供应商/模型不存在、供应商或模型禁用、Key 缺失
     */
    public ProviderRuntimeConfig runtimeConfig(long providerId, String modelKey) {
        AiProvider provider = providerMapper.findById(providerId);
        if (provider == null) {
            throw new BusinessException(ErrorCode.AI_PROVIDER_NOT_FOUND, "供应商不存在");
        }
        if (provider.getEnabled() == null || provider.getEnabled() != 1) {
            throw new BusinessException(ErrorCode.AI_PROVIDER_DISABLED, "供应商已禁用");
        }

        ProviderProtocol protocol = ProviderProtocol.fromCode(provider.getProtocol());
        if (protocol == null) {
            throw new BusinessException(ErrorCode.AI_PROVIDER_BAD_RESPONSE, "供应商协议不受支持");
        }

        AiModel model = null;
        if (modelKey != null && !modelKey.isBlank()) {
            model = modelMapper.findByProviderAndKey(providerId, modelKey);
            if (model == null) {
                throw new BusinessException(ErrorCode.AI_PROVIDER_NOT_FOUND, "模型不存在");
            }
            if (model.getEnabled() == null || model.getEnabled() != 1) {
                throw new BusinessException(ErrorCode.AI_PROVIDER_DISABLED, "模型已禁用");
            }
        }

        String apiKey;
        try {
            apiKey = credentialService.load(provider.getCode());
        } catch (BusinessException error) {
            if (error.code() == ErrorCode.CONFIG_KEY_UNAVAILABLE) {
                throw error;
            }
            throw new BusinessException(ErrorCode.CONFIG_KEY_UNAVAILABLE, "无法读取该供应商的 API Key");
        }

        return new ProviderRuntimeConfig(
                provider.getId(),
                provider.getCode(),
                protocol,
                provider.getBaseUrl(),
                apiKey,
                model == null ? modelKey : model.getModelKey(),
                readHeaders(provider.getExtraHeaders()),
                model == null ? null : model.getDefaultTemperature(),
                model == null ? null : model.getMaxOutputTokens());
    }

    /** 便于后续任务在供应商/模型变更后主动失效（当前无缓存，保留接口语义）。 */
    public void invalidate(long providerId) {
        log.debug("runtime config invalidate requested (no cache in V0.1)");
    }

    private Map<String, String> readHeaders(String json) {
        if (json == null || json.isBlank()) {
            return Map.of();
        }
        try {
            return objectMapper.readValue(json, new TypeReference<Map<String, String>>() { });
        } catch (Exception error) {
            log.warn("provider extra_headers is not valid json; ignored");
            return Map.of();
        }
    }
}
