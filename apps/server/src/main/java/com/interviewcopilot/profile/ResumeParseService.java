package com.interviewcopilot.profile;

import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.interviewcopilot.ai.AiAdapterFactory;
import com.interviewcopilot.ai.adapter.AiProtocolAdapter;
import com.interviewcopilot.ai.adapter.ProviderProtocol;
import com.interviewcopilot.ai.adapter.model.AiChatRequest;
import com.interviewcopilot.ai.adapter.model.AiChatRequest.ChatMessage;
import com.interviewcopilot.ai.adapter.model.AiStreamEvent;
import com.interviewcopilot.ai.adapter.model.CancellationToken;
import com.interviewcopilot.ai.adapter.model.ProviderRuntimeConfig;
import com.interviewcopilot.common.error.BusinessException;
import com.interviewcopilot.common.error.ErrorCode;
import com.interviewcopilot.profile.entity.ResumeDocument;
import com.interviewcopilot.profile.repository.ResumeDocumentMapper;
import com.interviewcopilot.provider.entity.AiProvider;
import com.interviewcopilot.provider.repository.AiProviderMapper;
import com.interviewcopilot.settings.SettingKeys;
import com.interviewcopilot.settings.SettingService;

/**
 * 简历结构化解析（TASK-067）。
 *
 * <p>流程：读取简历原文 → 构建提示词（**绝不包含 JD**）→ 复用 V0.1 的适配器（流式收集）
 * → 严格校验 JSON → 一个事务内**替换**旧的抽取产物，写入 `RESUME_EXTRACTED/PENDING`
 * 及原文来源。
 *
 * <p>数据一致性（用户要求 9）：只清理"抽取产物"（`source_type=RESUME_EXTRACTED`
 * 或 `confirm_status=PENDING`）；`USER_CONFIRMED`/`USER_ADDED` 一律不动。
 * 解析失败 → 事务回滚，不留半成品，只在简历上记录可读失败原因。
 */
@Service
public class ResumeParseService {

    private static final Logger log = LoggerFactory.getLogger(ResumeParseService.class);

    static final String SOURCE_RESUME_EXTRACTED = "RESUME_EXTRACTED";
    static final String STATUS_PENDING = "PENDING";

    private final ResumeDocumentMapper resumeMapper;
    private final ResumeParsePromptBuilder promptBuilder;
    private final AiAdapterFactory adapterFactory;
    private final AiProviderMapper providerMapper;
    private final SettingService settingService;
    private final ObjectMapper objectMapper;
    private final ExtractionWriter writer;

    public ResumeParseService(
            ResumeDocumentMapper resumeMapper,
            ResumeParsePromptBuilder promptBuilder,
            AiAdapterFactory adapterFactory,
            AiProviderMapper providerMapper,
            SettingService settingService,
            ObjectMapper objectMapper,
            ExtractionWriter writer) {
        this.resumeMapper = resumeMapper;
        this.promptBuilder = promptBuilder;
        this.adapterFactory = adapterFactory;
        this.providerMapper = providerMapper;
        this.settingService = settingService;
        this.objectMapper = objectMapper;
        this.writer = writer;
    }

    /** 解析结果摘要（不含简历内容）。 */
    public record ParseSummary(long resumeId, int works, int projects, int facts, boolean replaced) {
    }

    /**
     * 注意：这里**不加**外层 `@Transactional`。
     *
     * <p>原因（ADR-009）：Hikari 池固定为 1 条连接，`REQUIRES_NEW` 无法再开一条连接，
     * 会抛 `CannotCreateTransactionException`。而解析失败时需要把 `FAILED` 状态**保留下来**
     * （不能随回滚消失）。因此把事务边界收窄到"写库"这一步（见 ExtractionWriter），
     * 失败标记则在无事务状态下自动提交。
     */
    public ParseSummary parse(long resumeId) {
        ResumeDocument document = resumeMapper.findById(resumeId);
        if (document == null) {
            throw new BusinessException(ErrorCode.PROFILE_RESUME_NOT_FOUND, "简历不存在或已被删除");
        }
        String resumeText = document.getContentText();
        if (resumeText == null || resumeText.isBlank()) {
            throw new BusinessException(ErrorCode.PROFILE_PARSE_FAILED, "简历内容为空，无法解析");
        }

        String answer = callModel(promptBuilder.buildSystemPrompt(resumeText),
                promptBuilder.buildUserMessage());

        ResumeParsePayloadValidator.Payload payload;
        try {
            Object raw = objectMapper.readValue(extractJson(answer), Object.class);
            payload = ResumeParsePayloadValidator.validate(raw, resumeText);
        } catch (ResumeParsePayloadValidator.InvalidPayloadException invalid) {
            log.warn("resume parse rejected reason={} resumeId={}", invalid.reason(), resumeId);
            writer.markParseFailed(resumeId, invalid.reason());
            throw new BusinessException(ErrorCode.PROFILE_PARSE_FAILED,
                    "模型返回的结构不符合要求：" + invalid.reason());
        } catch (com.fasterxml.jackson.core.JsonProcessingException broken) {
            log.warn("resume parse returned non-json resumeId={}", resumeId);
            writer.markParseFailed(resumeId, "模型返回内容不是合法 JSON");
            throw new BusinessException(ErrorCode.PROFILE_PARSE_FAILED, "模型返回内容不是合法 JSON，请重试");
        }

        boolean replaced = writer.replaceExtraction(resumeId, payload);
        return new ParseSummary(resumeId, payload.works().size(), payload.projects().size(),
                payload.facts().size(), replaced);
    }

    /** 复用现有适配器，把流式增量拼成完整文本。 */
    private String callModel(String systemPrompt, String userMessage) {
        long providerId = requireDefaultProvider();
        String modelKey = settingService.get(SettingKeys.AI_DEFAULT_MODEL_KEY);
        if (modelKey == null || modelKey.isBlank()) {
            throw new BusinessException(ErrorCode.AI_PROVIDER_NOT_FOUND,
                    "尚未设置默认模型，请先在「供应商」页同步模型并设为默认");
        }
        AiProvider provider = providerMapper.findById(providerId);
        if (provider == null) {
            throw new BusinessException(ErrorCode.AI_PROVIDER_NOT_FOUND, "默认供应商不存在，请重新配置");
        }
        ProviderProtocol protocol = ProviderProtocol.fromCode(provider.getProtocol());
        if (protocol == null) {
            throw new BusinessException(ErrorCode.AI_PROVIDER_BAD_RESPONSE, "供应商协议暂不支持");
        }

        ProviderRuntimeConfig runtime = adapterFactory.runtimeConfig(providerId, modelKey);
        AiProtocolAdapter adapter = adapterFactory.adapterFor(protocol);
        AiChatRequest request = new AiChatRequest(
                List.of(ChatMessage.system(systemPrompt), ChatMessage.user(userMessage)),
                0.0, null, true);

        StringBuilder buffer = new StringBuilder();
        // 适配器把失败转成 AiProviderException（基线上游错误已归一化），这里只收集正文增量
        adapter.streamChat(runtime, request, event -> {
            if (event instanceof AiStreamEvent.TextDelta delta) {
                buffer.append(delta.content());
            }
        }, new CancellationToken("resume-parse-" + System.nanoTime()));

        String text = buffer.toString().trim();
        if (text.isEmpty()) {
            throw new BusinessException(ErrorCode.PROFILE_PARSE_FAILED, "模型未返回任何内容，请重试");
        }
        // 解析类调用只记录长度，不记录内容（日志脱敏）
        log.info("resume parse model output chars={}", text.length());
        return text;
    }

    private long requireDefaultProvider() {
        String value = settingService.get(SettingKeys.AI_DEFAULT_PROVIDER_ID);
        if (value == null || value.isBlank()) {
            throw new BusinessException(ErrorCode.AI_PROVIDER_NOT_FOUND,
                    "尚未设置默认供应商，请先在「供应商」页配置");
        }
        try {
            return Long.parseLong(value.trim());
        } catch (NumberFormatException error) {
            throw new BusinessException(ErrorCode.AI_PROVIDER_NOT_FOUND, "默认供应商配置无效");
        }
    }

    /** 从模型输出中提取 JSON 主体（容忍 ```json 围栏与前后解说）。 */
    static String extractJson(String answer) {
        String text = answer == null ? "" : answer.trim();
        int fence = text.indexOf("```");
        if (fence >= 0) {
            int start = text.indexOf('\n', fence);
            int end = text.indexOf("```", start + 1);
            if (start > 0 && end > start) {
                text = text.substring(start + 1, end).trim();
                if (text.startsWith("json")) {
                    text = text.substring(4).trim();
                }
            }
        }
        int first = text.indexOf('{');
        int last = text.lastIndexOf('}');
        if (first >= 0 && last > first) {
            text = text.substring(first, last + 1);
        }
        return text;
    }

    /** 抽取结果落库（独立接口便于单测与明确事务边界）。 */
    public interface ExtractionWriter {

        /**
         * 用新结果替换旧的抽取产物。
         *
         * @return 是否真的替换了既有抽取结果（false 表示首次解析）
         */
        boolean replaceExtraction(long resumeId, ResumeParsePayloadValidator.Payload payload);

        /** 记录解析失败（只写可读原因，不写简历内容）。 */
        void markParseFailed(long resumeId, String reason);
    }
}
