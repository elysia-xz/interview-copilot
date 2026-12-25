package com.interviewcopilot.job;

import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.interviewcopilot.ai.AiAdapterFactory;
import com.interviewcopilot.ai.DefaultModelResolver;
import com.interviewcopilot.ai.adapter.AiProtocolAdapter;
import com.interviewcopilot.ai.adapter.ProviderProtocol;
import com.interviewcopilot.ai.adapter.model.AiChatRequest;
import com.interviewcopilot.ai.adapter.model.AiChatRequest.ChatMessage;
import com.interviewcopilot.ai.adapter.model.AiStreamEvent;
import com.interviewcopilot.ai.adapter.model.CancellationToken;
import com.interviewcopilot.ai.adapter.model.ProviderRuntimeConfig;
import com.interviewcopilot.common.error.BusinessException;
import com.interviewcopilot.common.error.ErrorCode;

/**
 * JD 智能解析编排（TASK-071）。
 *
 * <p>流程：读取岗位 JD 原文 → 构建提示词（**不读取简历/个人资料表**）→ 复用 V0.1 适配器
 * 收集流式文本 → 严格校验 JSON → 独立事务写入岗位要求与解析状态。
 *
 * <p>注意：这里不加外层 {@code @Transactional}（ADR-009：Hikari 池固定 1 条连接），
 * AI 调用期间不持有数据库连接；成功/失败的状态落库由 {@link ResultWriter} 在短事务内完成。
 */
@Service
public class JobParseService {

    private static final Logger log = LoggerFactory.getLogger(JobParseService.class);

    static final String STATUS_PARSED = "PARSED";
    static final String STATUS_FAILED = "FAILED";

    private final JobService jobService;
    private final JobParsePromptBuilder promptBuilder;
    private final AiAdapterFactory adapterFactory;
    private final DefaultModelResolver modelResolver;
    private final ObjectMapper objectMapper;
    private final ResultWriter writer;

    public JobParseService(
            JobService jobService,
            JobParsePromptBuilder promptBuilder,
            AiAdapterFactory adapterFactory,
            DefaultModelResolver modelResolver,
            ObjectMapper objectMapper,
            ResultWriter writer) {
        this.jobService = jobService;
        this.promptBuilder = promptBuilder;
        this.adapterFactory = adapterFactory;
        this.modelResolver = modelResolver;
        this.objectMapper = objectMapper;
        this.writer = writer;
    }

    /**
     * 解析指定岗位的 JD 原文。
     *
     * @return 解析后的岗位详情（含重新读取的要求列表）
     */
    public JobService.JobDetail parse(long jobId) {
        JobService.JobDetail detail = jobService.get(jobId);
        String rawText = detail.job().getRawText();
        if (rawText == null || rawText.isBlank()) {
            throw new BusinessException(ErrorCode.PROFILE_PARSE_FAILED, "岗位描述为空，无法解析");
        }

        String answer = callModel(promptBuilder.buildSystemPrompt(rawText), promptBuilder.buildUserMessage());

        JobParsePayloadValidator.Payload payload;
        try {
            Object raw = objectMapper.readValue(extractJson(answer), Object.class);
            payload = JobParsePayloadValidator.validate(raw);
        } catch (JobParsePayloadValidator.InvalidPayloadException invalid) {
            log.warn("job parse rejected reason={} jobId={}", invalid.reason(), jobId);
            writer.markParseFailed(jobId, invalid.reason());
            throw new BusinessException(ErrorCode.PROFILE_PARSE_FAILED,
                    "模型返回的结构不符合要求：" + invalid.reason());
        } catch (JsonProcessingException broken) {
            log.warn("job parse returned non-json jobId={}", jobId);
            writer.markParseFailed(jobId, "模型返回内容不是合法 JSON");
            throw new BusinessException(ErrorCode.PROFILE_PARSE_FAILED, "模型返回内容不是合法 JSON，请重试");
        }

        writer.replace(jobId, payload);
        return jobService.get(jobId);
    }

    /** 复用现有适配器，把流式增量拼成完整文本。 */
    private String callModel(String systemPrompt, String userMessage) {
        DefaultModelResolver.ResolvedModel model = modelResolver.resolve();
        ProviderRuntimeConfig runtime = adapterFactory.runtimeConfig(model.providerId(), model.modelKey());
        ProviderProtocol protocol = runtime.protocol();
        AiProtocolAdapter adapter = adapterFactory.adapterFor(protocol);
        AiChatRequest request = new AiChatRequest(
                List.of(ChatMessage.system(systemPrompt), ChatMessage.user(userMessage)),
                0.0, null, true);

        StringBuilder buffer = new StringBuilder();
        adapter.streamChat(runtime, request, event -> {
            if (event instanceof AiStreamEvent.TextDelta delta) {
                buffer.append(delta.content());
            }
        }, new CancellationToken("job-parse-" + System.nanoTime()));

        String text = buffer.toString().trim();
        if (text.isEmpty()) {
            throw new BusinessException(ErrorCode.PROFILE_PARSE_FAILED, "模型未返回任何内容，请重试");
        }
        // 解析类调用只记录长度，不记录内容（日志脱敏）
        log.info("job parse model output chars={}", text.length());
        return text;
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

    /** 解析结果落库（独立接口便于单测与明确事务边界）。 */
    public interface ResultWriter {

        /** 用新结果替换旧的待确认要求；已确认/已拒绝的要求保留。 */
        void replace(long jobId, JobParsePayloadValidator.Payload payload);

        /** 记录解析失败状态（原因由调用方写日志，不写入 JD 原文）。 */
        void markParseFailed(long jobId, String reason);
    }
}
