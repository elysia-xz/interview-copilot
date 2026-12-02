package com.interviewcopilot.provider;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.interviewcopilot.common.error.BusinessException;
import com.interviewcopilot.common.error.ErrorCode;
import com.interviewcopilot.provider.dto.AggregatedModelResponse;
import com.interviewcopilot.provider.dto.ModelCreateRequest;
import com.interviewcopilot.provider.dto.ModelResponse;
import com.interviewcopilot.provider.dto.ModelSyncResult;
import com.interviewcopilot.provider.dto.ModelUpdateRequest;
import com.interviewcopilot.provider.entity.AiModel;
import com.interviewcopilot.provider.entity.AiProvider;
import com.interviewcopilot.provider.repository.AiModelMapper;
import com.interviewcopilot.provider.repository.AiProviderMapper;
import com.interviewcopilot.provider.spi.RemoteModelDiscovery;
import com.interviewcopilot.provider.spi.RemoteModelInfo;
import com.interviewcopilot.security.credential.CredentialService;

/**
 * 模型业务逻辑（TASK-018）。
 *
 * <p>语义要点：
 * <ul>
 *   <li>{@code UNIQUE(provider_id, model_key)} 冲突 → 409；供应商不存在 → 404；</li>
 *   <li>同一供应商至多一个默认模型：设置新默认时在同一事务内清除旧标记；</li>
 *   <li>删除默认模型**不自动指定**新默认（避免隐式行为），由用户显式设置；</li>
 *   <li>同步为"只增不删"：远端消失的本地模型保留；已存在模型只更新展示名，保留用户设置。</li>
 * </ul>
 */
@Service
public class ModelService {

    private static final Logger log = LoggerFactory.getLogger(ModelService.class);

    private final AiModelMapper modelMapper;
    private final AiProviderMapper providerMapper;
    private final RemoteModelDiscovery remoteModelDiscovery;
    private final CredentialService credentialService;

    public ModelService(
            AiModelMapper modelMapper,
            AiProviderMapper providerMapper,
            RemoteModelDiscovery remoteModelDiscovery,
            CredentialService credentialService) {
        this.modelMapper = modelMapper;
        this.providerMapper = providerMapper;
        this.remoteModelDiscovery = remoteModelDiscovery;
        this.credentialService = credentialService;
    }

    /** 某供应商下的全部模型（含禁用），按 sortOrder、id 排序。 */
    public List<ModelResponse> listByProvider(long providerId) {
        requireProvider(providerId);
        return modelMapper.listByProviderId(providerId).stream().map(ModelService::toResponse).toList();
    }

    /** 聚合模型列表（仅启用供应商；enabledOnly 时再过滤禁用模型）。 */
    public List<AggregatedModelResponse> listAggregated(boolean enabledOnly) {
        return modelMapper.listAggregated(enabledOnly);
    }

    /** 手工新增（API.md §5.3.9）。 */
    @Transactional
    public ModelResponse create(long providerId, ModelCreateRequest request) {
        requireProvider(providerId);
        String modelKey = request.modelKey().trim();
        if (modelMapper.findByProviderAndKey(providerId, modelKey) != null) {
            throw new BusinessException(ErrorCode.COMMON_CONFLICT, "该供应商下已存在同名模型");
        }

        AiModel model = new AiModel();
        model.setProviderId(providerId);
        model.setModelKey(modelKey);
        model.setDisplayName(request.displayName().trim());
        model.setContextWindow(request.contextWindow());
        model.setMaxOutputTokens(request.maxOutputTokens());
        model.setSupportsStream(toFlag(request.supportsStream(), true));
        model.setSupportsReasoning(toFlag(request.supportsReasoning(), false));
        model.setDefaultTemperature(normalizeTemperature(request.defaultTemperature(), 0.7));
        model.setEnabled(toFlag(request.enabled(), true));
        model.setSortOrder(request.sortOrder() == null ? 0 : request.sortOrder());

        boolean wantDefault = Boolean.TRUE.equals(request.isDefault());
        if (wantDefault) {
            modelMapper.clearDefault(providerId);
        }
        model.setIsDefault(wantDefault ? 1 : 0);

        modelMapper.insert(model);
        return toResponse(requireModel(model.getId()));
    }

    /** 部分更新（API.md §5.4.1）。 */
    @Transactional
    public ModelResponse update(long id, ModelUpdateRequest request) {
        AiModel existing = requireModel(id);
        if (request.providerId() != null) {
            throw validation("providerId", "providerId 不可修改");
        }
        if (request.modelKey() != null) {
            throw validation("modelKey", "modelKey 不可修改");
        }

        AiModel patch = new AiModel();
        patch.setId(existing.getId());
        if (request.displayName() != null) {
            String name = request.displayName().trim();
            if (name.isEmpty()) {
                throw validation("displayName", "displayName 不能为空");
            }
            patch.setDisplayName(name);
        }
        if (request.contextWindow() != null) {
            patch.setContextWindow(request.contextWindow());
        }
        if (request.maxOutputTokens() != null) {
            patch.setMaxOutputTokens(request.maxOutputTokens());
        }
        if (request.supportsStream() != null) {
            patch.setSupportsStream(request.supportsStream() ? 1 : 0);
        }
        if (request.supportsReasoning() != null) {
            patch.setSupportsReasoning(request.supportsReasoning() ? 1 : 0);
        }
        if (request.defaultTemperature() != null) {
            patch.setDefaultTemperature(normalizeTemperature(request.defaultTemperature(), 0.7));
        }
        if (request.enabled() != null) {
            patch.setEnabled(request.enabled() ? 1 : 0);
        }
        if (request.sortOrder() != null) {
            patch.setSortOrder(request.sortOrder());
        }
        if (request.isDefault() != null) {
            if (request.isDefault()) {
                // 同供应商内互斥：先清旧默认再置新默认
                modelMapper.clearDefault(existing.getProviderId());
                patch.setIsDefault(1);
            } else {
                patch.setIsDefault(0);
            }
        }

        modelMapper.update(patch);
        return toResponse(requireModel(id));
    }

    /**
     * 删除（API.md §5.4.2）：若删除的是默认模型，该供应商此后无默认（不隐式指定）。
     */
    @Transactional
    public void delete(long id) {
        AiModel existing = requireModel(id);
        boolean wasDefault = existing.getIsDefault() != null && existing.getIsDefault() == 1;
        modelMapper.deleteById(id);
        log.info("model deleted (wasDefault={})", wasDefault);
    }

    /**
     * 同步远端模型（API.md §5.3.7）。
     *
     * <p>失败语义：上游错误直接抛出（业务异常），**整个事务回滚**，不留半批数据。
     */
    @Transactional
    public ModelSyncResult sync(long providerId) {
        AiProvider provider = requireProvider(providerId);
        if (provider.getEnabled() == null || provider.getEnabled() != 1) {
            throw new BusinessException(ErrorCode.AI_PROVIDER_DISABLED, "供应商已禁用，无法同步模型");
        }
        if (!credentialService.exists(provider.getCode())) {
            throw new BusinessException(ErrorCode.CONFIG_KEY_UNAVAILABLE, "该供应商尚未配置 API Key");
        }

        List<RemoteModelInfo> remote = remoteModelDiscovery.listModels(providerId);
        if (remote == null) {
            throw new BusinessException(ErrorCode.AI_PROVIDER_BAD_RESPONSE, "上游未返回模型列表");
        }

        boolean providerHasModels = modelMapper.countByProviderId(providerId) > 0;
        int imported = 0;
        int updated = 0;
        List<Long> touchedIds = new ArrayList<>();

        for (RemoteModelInfo item : remote) {
            String modelKey = item.modelKey().trim();
            AiModel existing = modelMapper.findByProviderAndKey(providerId, modelKey);
            if (existing == null) {
                AiModel model = new AiModel();
                model.setProviderId(providerId);
                model.setModelKey(modelKey);
                model.setDisplayName(item.effectiveDisplayName());
                model.setContextWindow(item.contextWindow());
                model.setMaxOutputTokens(item.maxOutputTokens());
                model.setSupportsStream(1);
                model.setSupportsReasoning(0);
                model.setDefaultTemperature(0.7);
                model.setEnabled(1);
                model.setSortOrder(0);
                // 供应商首个模型自动置默认（API.md §5.3.7 设计补充）
                model.setIsDefault(providerHasModels ? 0 : 1);
                modelMapper.insert(model);
                providerHasModels = true;
                imported++;
                touchedIds.add(model.getId());
            } else {
                // 已存在：只更新远端可确认的展示名，保留用户设置
                String remoteName = item.effectiveDisplayName();
                if (existing.getDisplayName() == null || !existing.getDisplayName().equals(remoteName)) {
                    AiModel patch = new AiModel();
                    patch.setId(existing.getId());
                    patch.setDisplayName(remoteName);
                    modelMapper.update(patch);
                    updated++;
                }
                touchedIds.add(existing.getId());
            }
        }

        List<ModelResponse> items = touchedIds.stream()
                .map(modelMapper::findById)
                .filter(java.util.Objects::nonNull)
                .map(ModelService::toResponse)
                .sorted(java.util.Comparator.comparing(ModelResponse::modelKey))
                .toList();

        log.info("model sync finished (imported={}, updated={})", imported, updated);
        return new ModelSyncResult(imported, updated, items);
    }

    // ------------------------------------------------------------------

    private AiProvider requireProvider(long providerId) {
        if (providerId <= 0) {
            throw validation("id", "id 必须为正整数");
        }
        AiProvider provider = providerMapper.findById(providerId);
        if (provider == null) {
            throw new BusinessException(ErrorCode.COMMON_NOT_FOUND, "供应商不存在");
        }
        return provider;
    }

    private AiModel requireModel(long id) {
        if (id <= 0) {
            throw validation("id", "id 必须为正整数");
        }
        AiModel model = modelMapper.findById(id);
        if (model == null) {
            throw new BusinessException(ErrorCode.COMMON_NOT_FOUND, "模型不存在");
        }
        return model;
    }

    private static int toFlag(Boolean value, boolean defaultValue) {
        return value == null ? (defaultValue ? 1 : 0) : (value ? 1 : 0);
    }

    private static double normalizeTemperature(Double value, double defaultValue) {
        if (value == null) {
            return defaultValue;
        }
        if (value < 0.0 || value > 2.0) {
            throw validation("defaultTemperature", "defaultTemperature 必须在 0–2 之间");
        }
        return value;
    }

    private static ModelResponse toResponse(AiModel model) {
        return new ModelResponse(
                model.getId(),
                model.getProviderId() == null ? 0L : model.getProviderId(),
                model.getModelKey(),
                model.getDisplayName(),
                model.getContextWindow(),
                model.getMaxOutputTokens(),
                model.getSupportsStream() != null && model.getSupportsStream() == 1,
                model.getSupportsReasoning() != null && model.getSupportsReasoning() == 1,
                model.getDefaultTemperature() == null ? 0.7 : model.getDefaultTemperature(),
                model.getIsDefault() != null && model.getIsDefault() == 1,
                model.getEnabled() != null && model.getEnabled() == 1,
                model.getSortOrder() == null ? 0 : model.getSortOrder(),
                model.getCreatedAt(),
                model.getUpdatedAt());
    }

    private static BusinessException validation(String field, String message) {
        return new BusinessException(
                ErrorCode.COMMON_VALIDATION_FAILED, "参数校验失败",
                Map.of("fields", List.of(Map.of("field", field, "message", message))));
    }
}
