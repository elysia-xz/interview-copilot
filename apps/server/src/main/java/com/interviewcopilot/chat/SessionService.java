package com.interviewcopilot.chat;

import java.util.List;
import java.util.Map;
import java.util.Set;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.interviewcopilot.chat.dto.SessionCreateRequest;
import com.interviewcopilot.chat.dto.SessionResponse;
import com.interviewcopilot.chat.dto.SessionUpdateRequest;
import com.interviewcopilot.chat.entity.ChatSession;
import com.interviewcopilot.chat.repository.ChatSessionMapper;
import com.interviewcopilot.common.api.PageResult;
import com.interviewcopilot.common.error.BusinessException;
import com.interviewcopilot.common.error.ErrorCode;
import com.interviewcopilot.settings.SettingKeys;
import com.interviewcopilot.settings.SettingService;

/**
 * 会话服务（TASK-026，API.md §5.6）。
 *
 * <p>要点：
 * <ul>
 *   <li>分页参数归一化：{@code page>=1}、{@code 1<=size<=100}，越界抛 400（API.md 允许 400）；</li>
 *   <li>排序：{@code pinned DESC → COALESCE(last_message_at, created_at) DESC → id DESC}；</li>
 *   <li>{@code keyword} 转义 {@code %}、{@code _}、{@code \}，避免用户输入被当作通配符；</li>
 *   <li>删除依赖 {@code ON DELETE CASCADE} 级联消息。</li>
 * </ul>
 */
@Service
public class SessionService {

    private static final Logger log = LoggerFactory.getLogger(SessionService.class);

    static final String DEFAULT_TITLE = "新会话";
    static final String DEFAULT_SCENE = "QA";
    static final String DEFAULT_PROMPT_CODE = "QA_DEFAULT";
    static final Set<String> SCENES = Set.of("QA", "MOCK_INTERVIEW", "WRITTEN_TEST");
    static final int MAX_PAGE_SIZE = 100;

    private final ChatSessionMapper sessionMapper;
    private final SettingService settingService;

    public SessionService(ChatSessionMapper sessionMapper, SettingService settingService) {
        this.sessionMapper = sessionMapper;
        this.settingService = settingService;
    }

    /** 新建会话（API.md §5.6.1）。 */
    @Transactional
    public SessionResponse create(SessionCreateRequest request) {
        SessionCreateRequest safe = request == null
                ? new SessionCreateRequest(null, null, null, null, null)
                : request;

        String title = safe.title() == null || safe.title().isBlank()
                ? DEFAULT_TITLE
                : safe.title().trim();
        if (title.length() > 100) {
            throw validation("title", "title 长度不能超过 100");
        }
        String scene = safe.scene() == null || safe.scene().isBlank()
                ? DEFAULT_SCENE
                : safe.scene().trim().toUpperCase(java.util.Locale.ROOT);
        if (!SCENES.contains(scene)) {
            throw validation("scene", "scene 须为 QA、MOCK_INTERVIEW 或 WRITTEN_TEST");
        }
        if (safe.providerId() != null && safe.providerId() <= 0) {
            throw validation("providerId", "providerId 须为正整数");
        }

        ChatSession session = new ChatSession();
        session.setTitle(title);
        session.setScene(scene);
        session.setProviderId(safe.providerId() != null
                ? safe.providerId()
                : defaultProviderId());
        session.setModelKey(safe.modelKey() != null && !safe.modelKey().isBlank()
                ? safe.modelKey().trim()
                : defaultModelKey());
        session.setPromptCode(safe.promptCode() == null || safe.promptCode().isBlank()
                ? DEFAULT_PROMPT_CODE
                : safe.promptCode().trim());
        session.setMessageCount(0);
        session.setPinned(0);
        session.setArchived(0);

        sessionMapper.insert(session);
        return toResponse(sessionMapper.findById(session.getId()));
    }

    private Long defaultProviderId() {
        String value = settingService.get(SettingKeys.AI_DEFAULT_PROVIDER_ID);
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            long id = Long.parseLong(value.trim());
            return id > 0 ? id : null;
        } catch (NumberFormatException ignored) {
            return null;
        }
    }

    private String defaultModelKey() {
        String value = settingService.get(SettingKeys.AI_DEFAULT_MODEL_KEY);
        return value == null || value.isBlank() ? null : value.trim();
    }

    /** 分页列表（API.md §5.6.2）。 */
    public PageResult<SessionResponse> list(int page, int size, String keyword, Boolean archived) {
        int safePage = normalizePage(page);
        int safeSize = normalizeSize(size);
        String escapedKeyword = escapeLike(keyword);
        Integer archivedFilter = archived == null ? null : (archived ? 1 : 0);
        int offset = (safePage - 1) * safeSize;

        List<ChatSession> rows = sessionMapper.search(archivedFilter, escapedKeyword, offset, safeSize);
        int total = sessionMapper.countSearch(archivedFilter, escapedKeyword);
        List<SessionResponse> items = rows.stream().map(SessionService::toResponse).toList();
        return PageResult.of(items, total, safePage, safeSize);
    }

    /** 会话详情（API.md §5.6.3）。 */
    public SessionResponse get(long id) {
        return toResponse(requireSession(id));
    }

    /** 部分更新（API.md §5.6.4）。 */
    @Transactional
    public SessionResponse update(long id, SessionUpdateRequest request) {
        ChatSession existing = requireSession(id);
        if (request == null || request.isEmpty()) {
            throw validation("items", "至少需要提供一个待更新字段");
        }
        if (request.title() != null) {
            String title = request.title().trim();
            if (title.isEmpty()) {
                throw validation("title", "title 不能为空");
            }
            if (title.length() > 100) {
                throw validation("title", "title 长度不能超过 100");
            }
        }

        boolean systemPromptSet = request.systemPrompt() != null;
        String systemPrompt = systemPromptSet ? request.systemPrompt().value() : null;

        sessionMapper.patch(
                existing.getId(),
                request.title() == null ? null : request.title().trim(),
                request.pinned() == null ? null : (request.pinned() ? 1 : 0),
                request.archived() == null ? null : (request.archived() ? 1 : 0),
                systemPrompt,
                systemPromptSet);
        return toResponse(requireSession(id));
    }

    /** 删除会话（级联消息，API.md §5.6.5）。 */
    @Transactional
    public void delete(long id) {
        requireSession(id);
        sessionMapper.deleteById(id);
        log.info("chat session deleted (cascade messages)");
    }

    /** 供消息服务复用：会话存在性校验。 */
    public ChatSession requireSession(long id) {
        if (id <= 0) {
            throw validation("id", "id 须为正整数");
        }
        ChatSession session = sessionMapper.findById(id);
        if (session == null) {
            throw new BusinessException(ErrorCode.COMMON_NOT_FOUND, "会话不存在");
        }
        return session;
    }

    // ------------------------------------------------------------------

    static int normalizePage(int page) {
        if (page < 1) {
            throw validation("page", "page 须大于等于 1");
        }
        return page;
    }

    static int normalizeSize(int size) {
        if (size < 1 || size > MAX_PAGE_SIZE) {
            throw validation("size", "size 须在 1 到 100 之间");
        }
        return size;
    }

    /**
     * LIKE 转义：{@code \} → {@code \\}、{@code %} → {@code \%}、{@code _} → {@code \_}。
     *
     * <p>顺序很重要：必须**先**转义反斜杠，否则会把后续插入的转义符二次转义。
     */
    static String escapeLike(String keyword) {
        if (keyword == null || keyword.isBlank()) {
            return null;
        }
        String escaped = keyword.trim()
                .replace("\\", "\\\\")
                .replace("%", "\\%")
                .replace("_", "\\_");
        return "%" + escaped + "%";
    }

    static SessionResponse toResponse(ChatSession session) {
        if (session == null) {
            return null;
        }
        return new SessionResponse(
                session.getId(),
                session.getTitle(),
                session.getScene(),
                session.getProviderId(),
                session.getModelKey(),
                session.getPromptCode(),
                session.getSystemPrompt(),
                session.getMessageCount() == null ? 0 : session.getMessageCount(),
                session.getPinned() != null && session.getPinned() == 1,
                session.getArchived() != null && session.getArchived() == 1,
                session.getCreatedAt(),
                session.getUpdatedAt(),
                session.getLastMessageAt());
    }

    private static BusinessException validation(String field, String message) {
        return new BusinessException(ErrorCode.COMMON_VALIDATION_FAILED, "参数校验失败",
                Map.of("fields", List.of(Map.of("field", field, "message", message))));
    }
}
