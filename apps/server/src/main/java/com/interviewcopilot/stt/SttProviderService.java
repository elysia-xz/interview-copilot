package com.interviewcopilot.stt;

import java.net.URI;
import java.util.List;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.interviewcopilot.common.error.BusinessException;
import com.interviewcopilot.common.error.ErrorCode;
import com.interviewcopilot.security.credential.CredentialBackend;
import com.interviewcopilot.security.credential.CredentialService;
import com.interviewcopilot.security.credential.MaskUtil;
import com.interviewcopilot.stt.dto.SttProviderCreateRequest;
import com.interviewcopilot.stt.dto.SttProviderResponse;
import com.interviewcopilot.stt.dto.SttProviderUpdateRequest;
import com.interviewcopilot.stt.entity.SttProvider;
import com.interviewcopilot.stt.repository.SttProviderMapper;

/**
 * STT 供应商配置服务（TASK-084 / ADR-025）。
 *
 * <p>与 LLM 供应商（`ai_provider`）完全隔离：
 * <ul>
 *   <li>独立表 {@code stt_provider}、独立凭据前缀 {@code InterviewCopilot:stt-provider:<code>}；</li>
 *   <li>响应不回显 API Key/credentialRef，只返回 {@code hasCredential} 与末 4 位 {@code keyHint}；</li>
 *   <li>协议当前仅支持 {@code OPENAI_STT}（OpenAI 兼容的 /audio/transcriptions）；</li>
 *   <li>保存/删除凭据与写库的边界：凭据成功后才写 DB；写库失败时补偿删除凭据。</li>
 * </ul>
 *
 * <p>本服务不发送音频；连通性测试仅探测 `/models`（见 {@link SttProviderProbeService}）。
 */
@Service
public class SttProviderService {

    private static final Logger log = LoggerFactory.getLogger(SttProviderService.class);
    public static final String PROTOCOL_OPENAI_STT = "OPENAI_STT";

    private final SttProviderMapper mapper;
    private final CredentialService credentialService;

    public SttProviderService(SttProviderMapper mapper, CredentialService credentialService) {
        this.mapper = mapper;
        this.credentialService = credentialService;
    }

    public List<SttProviderResponse> list() {
        return mapper.listAll().stream().map(this::toResponse).toList();
    }

    public SttProviderResponse get(long id) {
        return toResponse(require(id));
    }

    @Transactional
    public SttProviderResponse create(SttProviderCreateRequest request) {
        if (request == null) {
            throw validation("body", "请求体不能为空");
        }
        String code = request.code() == null ? "" : request.code().trim();
        if (!MaskUtil.isValidProviderCode(code)) {
            throw validation("code", "code 只允许小写字母、数字与连字符，长度 1–64，且不以连字符开头");
        }
        String name = request.name() == null ? "" : request.name().trim();
        if (name.isEmpty()) {
            throw validation("name", "name 不能为空");
        }
        if (name.length() > 120) {
            throw validation("name", "name 不能超过 120 字符");
        }
        if (mapper.findByCode(code) != null) {
            throw new BusinessException(ErrorCode.COMMON_CONFLICT, "STT 供应商 code 已存在");
        }
        String protocol = request.protocol() == null || request.protocol().isBlank()
                ? PROTOCOL_OPENAI_STT
                : request.protocol().trim();
        validateProtocol(protocol);
        String baseUrl = normalizeBaseUrl(request.baseUrl());
        String language = trimToNull(request.language());

        SttProvider entity = new SttProvider();
        entity.setCode(code);
        entity.setName(name);
        entity.setProtocol(protocol);
        entity.setBaseUrl(baseUrl);
        entity.setLanguage(language);
        entity.setEnabled(Boolean.FALSE.equals(request.enabled()) ? 0 : 1);
        entity.setIsBuiltin(0);
        entity.setSortOrder(request.sortOrder() == null ? 0 : request.sortOrder());

        String apiKey = trimToNull(request.apiKey());
        boolean credentialWritten = false;
        if (apiKey != null) {
            credentialService.saveStt(code, apiKey);
            credentialWritten = true;
            entity.setCredentialRef(credentialService.backend().ref());
            entity.setKeyHint(MaskUtil.keyHint(apiKey));
        }
        try {
            mapper.insert(entity);
        } catch (RuntimeException error) {
            if (credentialWritten) {
                try {
                    credentialService.deleteStt(code);
                } catch (RuntimeException cleanupError) {
                    log.warn("stt credential rollback failed after insert error");
                }
            }
            throw error;
        }
        log.info("stt provider created (hasCredential={})", credentialWritten);
        return toResponse(require(entity.getId()));
    }

    @Transactional
    public SttProviderResponse update(long id, SttProviderUpdateRequest request) {
        SttProvider existing = require(id);
        if (request == null) {
            throw validation("body", "请求体不能为空");
        }
        if (request.code() != null && !request.code().equals(existing.getCode())) {
            throw validation("code", "code 创建后不可修改");
        }

        String name = null;
        if (request.name() != null) {
            name = request.name().trim();
            if (name.isEmpty()) {
                throw validation("name", "name 不能为空");
            }
            if (name.length() > 120) {
                throw validation("name", "name 不能超过 120 字符");
            }
        }
        String protocol = request.protocol() == null ? null : request.protocol().trim();
        if (protocol != null) {
            validateProtocol(protocol);
        }
        String baseUrl = request.baseUrl() == null ? null : normalizeBaseUrl(request.baseUrl());
        String language = null;
        boolean languageClear = false;
        if (request.language() != null) {
            language = request.language().trim();
            languageClear = language.isEmpty();
            if (languageClear) {
                language = null;
            }
        }
        Integer enabled = request.enabled() == null ? null : (request.enabled() ? 1 : 0);
        Integer sortOrder = request.sortOrder();
        String apiKey = trimToNull(request.apiKey());
        String credentialRef = null;
        String keyHint = null;
        boolean keyHintClear = false;

        boolean noFieldChange = name == null && protocol == null && baseUrl == null
                && request.language() == null && enabled == null && sortOrder == null && apiKey == null;
        if (noFieldChange) {
            return toResponse(existing);
        }

        if (apiKey != null) {
            credentialService.saveStt(existing.getCode(), apiKey);
            credentialRef = credentialService.backend().ref();
            keyHint = MaskUtil.keyHint(apiKey);
        }

        mapper.update(id, name, protocol, baseUrl, language, languageClear,
                enabled, sortOrder, credentialRef, keyHint, keyHintClear);
        log.info("stt provider updated (hasNewCredential={})", apiKey != null);
        return toResponse(require(id));
    }

    /**
     * 删除：先删 STT 前缀凭据（幂等）再删 DB 行。
     * 只删除 {@code InterviewCopilot:stt-provider:<code>}，不会影响同名 AI 供应商凭据。
     */
    @Transactional
    public void delete(long id) {
        SttProvider existing = require(id);
        try {
            credentialService.deleteStt(existing.getCode());
        } catch (BusinessException error) {
            if (error.code() == ErrorCode.CONFIG_CREDENTIAL_DELETE_FAILED) {
                throw error;
            }
            log.warn("stt credential delete skipped: {}", error.code());
        }
        mapper.deleteById(id);
        log.info("stt provider deleted");
    }

    public SttProvider require(long id) {
        if (id <= 0) {
            throw validation("id", "id 须为正整数");
        }
        SttProvider entity = mapper.findById(id);
        if (entity == null) {
            throw new BusinessException(ErrorCode.COMMON_NOT_FOUND, "STT 供应商不存在");
        }
        return entity;
    }

    /** 供 TASK-082/083 的面试会话校验 sttProviderId 是否存在。 */
    public boolean exists(long id) {
        return id > 0 && mapper.findById(id) != null;
    }

    /** 读取凭据用于 TASK-085 转写/本任务连通性测试；调用方须及时丢弃明文。 */
    public String loadApiKey(SttProvider provider) {
        return credentialService.loadStt(provider.getCode());
    }

    public boolean hasCredential(String code) {
        try {
            return credentialService.existsStt(code);
        } catch (RuntimeException error) {
            log.warn("stt credential probe failed");
            return false;
        }
    }

    private SttProviderResponse toResponse(SttProvider entity) {
        boolean hasCredential = hasCredential(entity.getCode());
        return new SttProviderResponse(
                entity.getId(),
                entity.getCode(),
                entity.getName(),
                entity.getProtocol(),
                entity.getBaseUrl(),
                entity.getLanguage(),
                hasCredential,
                hasCredential ? entity.getKeyHint() : null,
                entity.getEnabled() != null && entity.getEnabled() == 1,
                entity.getIsBuiltin() != null && entity.getIsBuiltin() == 1,
                entity.getSortOrder() == null ? 0 : entity.getSortOrder(),
                entity.getCreatedAt(),
                entity.getUpdatedAt());
    }

    private static void validateProtocol(String protocol) {
        if (!PROTOCOL_OPENAI_STT.equals(protocol)) {
            throw validation("protocol", "protocol 目前仅支持 OPENAI_STT");
        }
    }

    /**
     * Base URL 校验：必须是合法 http/https URL；非回环地址必须使用 HTTPS
     * （音频/密钥不得明文发往远程主机，ADR-026；本地回环仅用于开发/测试）。
     */
    static String normalizeBaseUrl(String raw) {
        String value = trimToNull(raw);
        if (value == null) {
            throw validation("baseUrl", "baseUrl 不能为空（例如 https://api.openai.com/v1）");
        }
        while (value.endsWith("/")) {
            value = value.substring(0, value.length() - 1);
        }
        URI uri;
        try {
            uri = URI.create(value);
        } catch (IllegalArgumentException error) {
            throw validation("baseUrl", "baseUrl 不是合法 URL");
        }
        String scheme = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase();
        String host = uri.getHost();
        if (host == null || host.isBlank() || !("http".equals(scheme) || "https".equals(scheme))) {
            throw validation("baseUrl", "baseUrl 必须是 http/https URL");
        }
        if (uri.getRawUserInfo() != null) {
            throw validation("baseUrl", "baseUrl 不能包含用户名/密码");
        }
        if ("http".equals(scheme) && !isLoopback(host)) {
            throw validation("baseUrl", "STT 供应商 Base URL 必须使用 HTTPS（本地回环地址除外）");
        }
        return value;
    }

    private static boolean isLoopback(String host) {
        String h = host.toLowerCase();
        return "localhost".equals(h) || "127.0.0.1".equals(h) || "::1".equals(h) || "[::1]".equals(h);
    }

    private static String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    private static BusinessException validation(String field, String message) {
        return new BusinessException(ErrorCode.COMMON_VALIDATION_FAILED, "参数校验失败",
                Map.of("fields", List.of(Map.of("field", field, "message", message))));
    }

    /** 供测试/诊断：当前凭据后端标识。 */
    public CredentialBackend credentialBackend() {
        return credentialService.backend();
    }
}
