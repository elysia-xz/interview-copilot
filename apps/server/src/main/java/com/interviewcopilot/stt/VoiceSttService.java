package com.interviewcopilot.stt;

import java.sql.PreparedStatement;
import java.sql.Statement;
import java.util.List;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.multipart.MultipartFile;

import com.interviewcopilot.common.error.BusinessException;
import com.interviewcopilot.common.error.ErrorCode;
import com.interviewcopilot.stt.adapter.OpenAiSttAdapter;
import com.interviewcopilot.stt.adapter.SttAudio;
import com.interviewcopilot.stt.adapter.SttProtocol;
import com.interviewcopilot.stt.adapter.SttResult;
import com.interviewcopilot.stt.adapter.SttRuntimeConfig;
import com.interviewcopilot.stt.dto.VoiceSttResponse;
import com.interviewcopilot.stt.entity.SttProvider;

/**
 * `/voice/stt` 转写编排（TASK-085 / ADR-025 / ADR-026）。
 *
 * <p>流程：校验音频（≤5 MB、MIME/魔数）→ 解析面试会话（可选）→ 选择已启用的 STT 供应商并读取凭据 →
 * 调 STT 适配器（**事务之外**，避免 Hikari 单连接自锁，ADR-009）→ 仅在面试留存策略为 `SAVE`
 * 时把转写文本写入 `voice_utterance`（短事务）。**音频从不写数据库、不写任何文件、不进日志。**
 */
@Service
public class VoiceSttService {

    private static final Logger log = LoggerFactory.getLogger(VoiceSttService.class);

    private final SttAudioValidator audioValidator;
    private final SttProviderService sttProviderService;
    private final OpenAiSttAdapter adapter;
    private final JdbcTemplate jdbc;
    private final TransactionTemplate transactionTemplate;

    public VoiceSttService(
            SttAudioValidator audioValidator,
            SttProviderService sttProviderService,
            OpenAiSttAdapter adapter,
            JdbcTemplate jdbc,
            TransactionTemplate transactionTemplate) {
        this.audioValidator = audioValidator;
        this.sttProviderService = sttProviderService;
        this.adapter = adapter;
        this.jdbc = jdbc;
        this.transactionTemplate = transactionTemplate;
    }

    /**
     * 转写一轮音频。
     *
     * @param audio       音频上传（仅内存）
     * @param interviewId 可选：面试会话 id；提供时使用其绑定的 STT 供应商并按留存策略落库
     * @param providerId  可选：STT 供应商 id（优先于会话绑定；二者至少一个）
     * @param speaker     说话人（仅支持 USER）
     */
    public VoiceSttResponse transcribe(
            MultipartFile audio, Long interviewId, Long providerId, String speaker) {
        String effectiveSpeaker = speaker == null || speaker.isBlank()
                ? "USER"
                : speaker.trim().toUpperCase(java.util.Locale.ROOT);
        if (!"USER".equals(effectiveSpeaker)) {
            throw validation("speaker", "speaker 仅支持 USER（本功能仅做用户语音输入）");
        }
        SttAudio validatedAudio = audioValidator.validate(audio);

        Long chatSessionId = null;
        String retention = null;
        Long resolvedProviderId = providerId;
        if (interviewId != null) {
            if (interviewId <= 0) {
                throw validation("interviewId", "interviewId 须为正整数");
            }
            List<Map<String, Object>> rows = jdbc.queryForList(
                    "SELECT session_id, status, transcript_retention, stt_provider_id "
                            + "FROM interview_session WHERE id = ?", interviewId);
            if (rows.isEmpty()) {
                throw new BusinessException(ErrorCode.COMMON_NOT_FOUND, "面试会话不存在");
            }
            Map<String, Object> row = rows.get(0);
            if (!"ACTIVE".equals(row.get("status"))) {
                throw new BusinessException(ErrorCode.INTERVIEW_SESSION_CLOSED, "面试会话已结束");
            }
            chatSessionId = ((Number) row.get("session_id")).longValue();
            retention = row.get("transcript_retention") == null
                    ? "DISCARD"
                    : String.valueOf(row.get("transcript_retention"));
            if (resolvedProviderId == null && row.get("stt_provider_id") != null) {
                resolvedProviderId = ((Number) row.get("stt_provider_id")).longValue();
            }
        }
        if (resolvedProviderId == null) {
            throw validation("providerId",
                    "未指定 STT 供应商：请提供 providerId 或在面试会话中绑定 STT 供应商");
        }

        SttProvider provider = sttProviderService.require(resolvedProviderId);
        if (provider.getEnabled() == null || provider.getEnabled() != 1) {
            throw new BusinessException(ErrorCode.AI_PROVIDER_DISABLED,
                    "STT 供应商已禁用，请启用后重试或改用文字输入");
        }
        if (!sttProviderService.hasCredential(provider.getCode())) {
            throw new BusinessException(ErrorCode.CONFIG_KEY_UNAVAILABLE,
                    "该 STT 供应商尚未配置 API Key，请先配置或改用文字输入");
        }

        SttProtocol protocol;
        try {
            protocol = SttProtocol.valueOf(provider.getProtocol());
        } catch (RuntimeException error) {
            throw validation("protocol", "不支持的 STT 协议：" + provider.getProtocol());
        }
        if (protocol != adapter.protocol()) {
            throw validation("protocol", "不支持的 STT 协议：" + provider.getProtocol());
        }

        // 网络调用在事务之外（ADR-009：Hikari max=1，不能持有数据库连接等网络 I/O）
        SttResult result;
        String apiKey = sttProviderService.loadApiKey(provider);
        try {
            result = adapter.transcribe(
                    new SttRuntimeConfig(provider.getBaseUrl(), apiKey, provider.getLanguage()),
                    validatedAudio);
        } finally {
            apiKey = null;
            validatedAudio = null;
        }
        String text = result.text() == null ? "" : result.text();

        Long utteranceId = null;
        boolean persisted = false;
        if (chatSessionId != null && "SAVE".equals(retention)) {
            final long sessionId = chatSessionId;
            final String speakerValue = effectiveSpeaker;
            final Integer duration = result.durationMs() == null
                    ? null
                    : (int) Math.min(Integer.MAX_VALUE, result.durationMs());
            utteranceId = transactionTemplate.execute(status -> insertUtterance(
                    sessionId, speakerValue, text, duration));
            persisted = utteranceId != null;
        }
        log.info("stt transcription finished (chars={}, durationMs={}, persisted={})",
                text.length(), result.durationMs(), persisted);
        return new VoiceSttResponse(
                text,
                result.language(),
                result.durationMs(),
                persisted,
                utteranceId,
                result.providerRequestId());
    }

    private Long insertUtterance(long chatSessionId, String speaker, String text, Integer durationMs) {
        KeyHolder keyHolder = new GeneratedKeyHolder();
        jdbc.update(connection -> {
            PreparedStatement statement = connection.prepareStatement(
                    "INSERT INTO voice_utterance (session_id, speaker, text, duration_ms, edited) "
                            + "VALUES (?, ?, ?, ?, 0)",
                    Statement.RETURN_GENERATED_KEYS);
            statement.setLong(1, chatSessionId);
            statement.setString(2, speaker);
            statement.setString(3, text);
            if (durationMs == null) {
                statement.setNull(4, java.sql.Types.INTEGER);
            } else {
                statement.setInt(4, durationMs);
            }
            return statement;
        }, keyHolder);
        Number key = keyHolder.getKey();
        return key == null ? null : key.longValue();
    }

    private static BusinessException validation(String field, String message) {
        return new BusinessException(ErrorCode.COMMON_VALIDATION_FAILED, "参数校验失败",
                Map.of("fields", List.of(Map.of("field", field, "message", message))));
    }
}
