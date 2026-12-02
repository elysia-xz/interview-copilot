package com.interviewcopilot.provider;

import java.net.URI;
import java.net.URISyntaxException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.interviewcopilot.common.error.BusinessException;
import com.interviewcopilot.common.error.ErrorCode;
import com.interviewcopilot.provider.dto.ProviderCreateRequest;
import com.interviewcopilot.provider.dto.ProviderResponse;
import com.interviewcopilot.provider.dto.ProviderUpdateRequest;
import com.interviewcopilot.provider.entity.AiProvider;
import com.interviewcopilot.provider.repository.AiModelMapper;
import com.interviewcopilot.provider.repository.AiProviderMapper;
import com.interviewcopilot.security.credential.CredentialBackend;
import com.interviewcopilot.security.credential.CredentialSaveOptions;
import com.interviewcopilot.security.credential.CredentialService;
import com.interviewcopilot.security.credential.MaskUtil;

/**
 * 供应商业务逻辑（TASK-017）。
 *
 * <p>凭据联动规则（API.md §5.3.2 备注）：
 * <ul>
 *   <li>创建带 {@code apiKey}：先写凭据 → 再落库；凭据失败整单失败（不留"有供应商无 Key"的脏数据）；</li>
 *   <li>落库失败：尽力删除刚写入的凭据（补偿），避免孤儿凭据；</li>
 *   <li>更新带 {@code apiKey}：覆盖凭据并更新 {@code key_hint}；</li>
 *   <li>删除：**先删凭据再删 DB 行**（顺序不可逆，见 DATABASE §6.2 / ER §8）。</li>
 * </ul>
 *
 * <p>响应永不含 {@code apiKey} / {@code credentialRef}。
 */
@Service
public class ProviderService {

    private static final Logger log = LoggerFactory.getLogger(ProviderService.class);

    private static final String PROTOCOL_OPENAI = "OPENAI_COMPATIBLE";

    private final AiProviderMapper providerMapper;
    private final AiModelMapper modelMapper;
    private final CredentialService credentialService;
    private final ObjectMapper objectMapper;

    public ProviderService(
            AiProviderMapper providerMapper,
            AiModelMapper modelMapper,
            CredentialService credentialService,
            ObjectMapper objectMapper) {
        this.providerMapper = providerMapper;
        this.modelMapper = modelMapper;
        this.credentialService = credentialService;
        this.objectMapper = objectMapper;
    }

    /** 列表：按 sortOrder、id 升序。 */
    public List<ProviderResponse> list() {
        return providerMapper.listAll().stream().map(this::toResponse).toList();
    }

    /** 详情；不存在 → 404 {@code AI_PROVIDER_NOT_FOUND}。 */
    public ProviderResponse get(long id) {
        return toResponse(requireProvider(id));
    }

    /**
     * 创建（API.md §5.3.2）。
     *
     * @throws BusinessException 409 code 已存在；400 校验失败；500 凭据写入失败
     */
    @Transactional
    public ProviderResponse create(ProviderCreateRequest request) {
        String code = request.code().trim();
        validateProtocol(request.protocol());
        String baseUrl = normalizeBaseUrl(request.baseUrl(), request.protocol());

        if (providerMapper.findByCode(code) != null) {
            throw conflict("code 已存在");
        }

        AiProvider entity = new AiProvider();
        entity.setCode(code);
        entity.setName(request.name().trim());
        entity.setProtocol(request.protocol());
        entity.setBaseUrl(baseUrl);
        entity.setExtraHeaders(writeHeaders(request.extraHeaders()));
        entity.setEnabled(Boolean.FALSE.equals(request.enabled()) ? 0 : 1);
        entity.setIsBuiltin(0);
        entity.setSortOrder(request.sortOrder() == null ? 0 : request.sortOrder());

        String apiKey = trimToNull(request.apiKey());
        boolean credentialWritten = false;
        if (apiKey != null) {
            // 未确认降级：CredMan 不可用时直接失败（ADR-019）
            credentialService.save(code, apiKey, CredentialSaveOptions.defaultDeny());
            credentialWritten = true;
            entity.setCredentialRef(credentialService.backend().ref());
            entity.setKeyHint(MaskUtil.keyHint(apiKey));
        }

        try {
            providerMapper.insert(entity);
        } catch (RuntimeException error) {
            if (credentialWritten) {
                // 补偿：落库失败时删除刚写入的凭据，避免孤儿
                try {
                    credentialService.delete(code);
                } catch (RuntimeException cleanupError) {
                    log.warn("credential rollback failed after insert error");
                }
            }
            throw error;
        }

        log.info("provider created (builtin=false, hasCredential={})", credentialWritten);
        return toResponse(requireProvider(entity.getId()));
    }

    /**
     * 更新（API.md §5.3.4）：部分更新；{@code apiKey} 非空则覆盖凭据。
     */
    @Transactional
    public ProviderResponse update(long id, ProviderUpdateRequest request) {
        AiProvider existing = requireProvider(id);

        if (request.code() != null) {
            throw validation("code", "code 创建后不可修改");
        }
        if (request.isBuiltin() != null) {
            throw validation("isBuiltin", "isBuiltin 不可修改");
        }

        AiProvider patch = new AiProvider();
        patch.setId(existing.getId());
        if (request.name() != null) {
            String name = request.name().trim();
            if (name.isEmpty()) {
                throw validation("name", "name 不能为空");
            }
            patch.setName(name);
        }
        if (request.protocol() != null) {
            validateProtocol(request.protocol());
            patch.setProtocol(request.protocol());
        }
        if (request.baseUrl() != null) {
            String protocol = patch.getProtocol() != null ? patch.getProtocol() : existing.getProtocol();
            patch.setBaseUrl(normalizeBaseUrl(request.baseUrl(), protocol));
        }
        if (request.extraHeaders() != null) {
            patch.setExtraHeaders(writeHeaders(request.extraHeaders()));
        }
        if (request.enabled() != null) {
            patch.setEnabled(request.enabled() ? 1 : 0);
        }
        if (request.sortOrder() != null) {
            patch.setSortOrder(request.sortOrder());
        }

        String apiKey = trimToNull(request.apiKey());
        if (apiKey != null) {
            credentialService.save(existing.getCode(), apiKey, CredentialSaveOptions.defaultDeny());
            patch.setCredentialRef(credentialService.backend().ref());
            patch.setKeyHint(MaskUtil.keyHint(apiKey));
        } else if (hasNoUpdatableField(patch)) {
            // 无任何字段变化：直接返回现状（避免仅因空 apiKey 触发 400）
            return toResponse(existing);
        }

        providerMapper.update(patch);
        log.info("provider updated (hasNewCredential={})", apiKey != null);
        return toResponse(requireProvider(id));
    }

    /**
     * 删除（API.md §5.3.5）：先删凭据（幂等）→ 再删 DB 行（模型级联）。
     *
     * @throws BusinessException 404 不存在；500 凭据删除失败（DB 行保留）
     */
    @Transactional
    public void delete(long id) {
        AiProvider existing = requireProvider(id);

        // 顺序不可逆：先凭据后 DB（失败则整单失败、DB 记录保留）
        try {
            credentialService.delete(existing.getCode());
        } catch (BusinessException error) {
            if (error.code() == ErrorCode.CONFIG_CREDENTIAL_DELETE_FAILED) {
                throw error;
            }
            // 其他（如后端不可用）按"凭据已不存在"处理，继续删除 DB 行
            log.warn("credential delete skipped: {}", error.code());
        }

        providerMapper.deleteById(id);
        log.info("provider deleted (models cascaded)");
    }

    // ------------------------------------------------------------------
    // 内部工具
    // ------------------------------------------------------------------

    private AiProvider requireProvider(long id) {
        if (id <= 0) {
            throw validation("id", "id 必须为正整数");
        }
        AiProvider entity = providerMapper.findById(id);
        if (entity == null) {
            throw new BusinessException(ErrorCode.AI_PROVIDER_NOT_FOUND, "供应商不存在");
        }
        return entity;
    }

    private ProviderResponse toResponse(AiProvider entity) {
        boolean hasCredential = safeHasCredential(entity.getCode());
        return new ProviderResponse(
                entity.getId(),
                entity.getCode(),
                entity.getName(),
                entity.getProtocol(),
                entity.getBaseUrl(),
                hasCredential ? entity.getKeyHint() : null,
                hasCredential,
                readHeaders(entity.getExtraHeaders()),
                entity.getEnabled() != null && entity.getEnabled() == 1,
                entity.getIsBuiltin() != null && entity.getIsBuiltin() == 1,
                entity.getSortOrder() == null ? 0 : entity.getSortOrder(),
                modelMapper.countByProviderId(entity.getId()),
                entity.getCreatedAt(),
                entity.getUpdatedAt());
    }

    private boolean safeHasCredential(String code) {
        try {
            return credentialService.exists(code);
        } catch (RuntimeException error) {
            // 凭据后端异常不应导致列表 500：降级为"未配置"
            log.warn("credential probe failed for provider list");
            return false;
        }
    }

    private void validateProtocol(String protocol) {
        if (!"OPENAI_COMPATIBLE".equals(protocol)
                && !"ANTHROPIC".equals(protocol)
                && !"GEMINI".equals(protocol)) {
            throw validation("protocol", "protocol 取值非法");
        }
    }

    /**
     * baseUrl 规范化：去尾部斜杠；非空时必须是合法 http/https URL。
     * 允许空值（种子中的自定义兼容端点由用户后续填写）。
     */
    private String normalizeBaseUrl(String baseUrl, String protocol) {
        String value = trimToNull(baseUrl);
        if (value == null) {
            if (PROTOCOL_OPENAI.equals(protocol)) {
                return "";
            }
            throw validation("baseUrl", "baseUrl 不能为空");
        }
        String normalized = value.endsWith("/") ? value.substring(0, value.length() - 1) : value;
        try {
            URI uri = new URI(normalized);
            String scheme = uri.getScheme();
            if (scheme == null || !(scheme.equals("https") || scheme.equals("http")) || uri.getHost() == null) {
                throw validation("baseUrl", "baseUrl 必须是合法的 http/https 地址");
            }
        } catch (URISyntaxException error) {
            throw validation("baseUrl", "baseUrl 必须是合法的 http/https 地址");
        }
        return normalized;
    }

    private String writeHeaders(Map<String, String> headers) {
        if (headers == null || headers.isEmpty()) {
            return null;
        }
        Map<String, String> sanitized = new LinkedHashMap<>();
        headers.forEach((key, value) -> {
            if (key == null || key.isBlank()) {
                return;
            }
            // 安全：附加头禁止携带凭据类头部（Key 只走 CredentialService）
            String lower = key.toLowerCase();
            if (lower.equals("authorization") || lower.equals("x-api-key") || lower.equals("api-key")) {
                throw validation("extraHeaders", "附加头不得包含鉴权头（Key 请使用 apiKey 字段）");
            }
            sanitized.put(key, value == null ? "" : value);
        });
        if (sanitized.isEmpty()) {
            return null;
        }
        try {
            return objectMapper.writeValueAsString(sanitized);
        } catch (JsonProcessingException error) {
            throw validation("extraHeaders", "extraHeaders 无法序列化");
        }
    }

    private Map<String, String> readHeaders(String json) {
        if (json == null || json.isBlank()) {
            return null;
        }
        try {
            return objectMapper.readValue(json, new TypeReference<Map<String, String>>() { });
        } catch (JsonProcessingException error) {
            log.warn("stored extra_headers is not valid json; returning null");
            return null;
        }
    }

    private static boolean hasNoUpdatableField(AiProvider patch) {
        return patch.getName() == null
                && patch.getProtocol() == null
                && patch.getBaseUrl() == null
                && patch.getExtraHeaders() == null
                && patch.getEnabled() == null
                && patch.getSortOrder() == null
                && patch.getCredentialRef() == null
                && patch.getKeyHint() == null;
    }

    private static String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    private static BusinessException conflict(String message) {
        return new BusinessException(ErrorCode.COMMON_CONFLICT, message);
    }

    private static BusinessException validation(String field, String message) {
        return new BusinessException(
                ErrorCode.COMMON_VALIDATION_FAILED, "参数校验失败",
                Map.of("fields", List.of(Map.of("field", field, "message", message))));
    }

    /** 供健康检查/诊断展示的后端类型（不涉及具体凭据）。 */
    public CredentialBackend credentialBackend() {
        return credentialService.backend();
    }
}
