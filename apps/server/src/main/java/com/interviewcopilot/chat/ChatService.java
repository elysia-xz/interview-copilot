package com.interviewcopilot.chat;

import java.io.OutputStream;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.interviewcopilot.ai.AiAdapterFactory;
import com.interviewcopilot.ai.AiStreamService;
import com.interviewcopilot.ai.AssembledPrompt;
import com.interviewcopilot.ai.CancellationTokenRegistry;
import com.interviewcopilot.ai.PromptAssembler;
import com.interviewcopilot.ai.SseStreamWriter;
import com.interviewcopilot.ai.TokenEstimator;
import com.interviewcopilot.ai.UsageRecorder;
import com.interviewcopilot.ai.adapter.model.AiChatRequest;
import com.interviewcopilot.ai.adapter.model.AiStreamEvent;
import com.interviewcopilot.chat.dto.ChatCompletionRequest;
import com.interviewcopilot.chat.dto.MessageResponse;
import com.interviewcopilot.chat.dto.SessionResponse;
import com.interviewcopilot.chat.entity.ChatMessage;
import com.interviewcopilot.chat.repository.ChatMessageMapper;
import com.interviewcopilot.chat.repository.ChatSessionMapper;
import com.interviewcopilot.common.error.BusinessException;
import com.interviewcopilot.common.error.ErrorCode;
import com.interviewcopilot.provider.repository.AiProviderMapper;
import com.interviewcopilot.settings.SettingKeys;
import com.interviewcopilot.settings.SettingService;

/**
 * 问答编排（TASK-027，基线 §7.2/§7.3）。
 *
 * <p>一次流式问答的步骤：
 * <ol>
 *   <li>校验 {@code requestId} 唯一（注册表占位，重复 → 409）；</li>
 *   <li>解析/创建会话，取历史（**先于**写入用户消息，避免把当前问题重复算进上下文）；</li>
 *   <li>装配系统提示词与上下文；</li>
 *   <li>写入 user 消息与 assistant 占位消息（PENDING）；</li>
 *   <li>发 {@code start} → 调适配器 → 转发 {@code delta}/{@code reasoning}；</li>
 *   <li>结束时回填 assistant 消息（COMPLETED/CANCELLED/FAILED）、写 {@code ai_call_log}、
 *       发 {@code usage} + {@code done}（错误则只发 {@code error}）。</li>
 * </ol>
 *
 * <p>**为什么内容在结束时一次性落库**：SQLite 单写者，逐 delta 更新会被写放大拖慢，
 * 且中途失败会产生半截数据。SSE 已经把增量实时推给前端，落库只需最终态。
 */
@Service
public class ChatService {

    private static final Logger log = LoggerFactory.getLogger(ChatService.class);

    private static final int SSE_HEARTBEAT_SECONDS = 15;
    private static final int AUTO_TITLE_MAX_CHARS = 30;

    private final SessionService sessionService;
    private final ChatSessionMapper sessionMapper;
    private final ChatMessageMapper messageMapper;
    private final PromptAssembler promptAssembler;
    private final AiStreamService aiStreamService;
    private final AiAdapterFactory adapterFactory;
    private final AiProviderMapper providerMapper;
    private final CancellationTokenRegistry tokenRegistry;
    private final UsageRecorder usageRecorder;
    private final TokenEstimator tokenEstimator;
    private final SettingService settingService;
    private final ObjectMapper objectMapper;
    private final TransactionTemplate transactionTemplate;

    public ChatService(
            SessionService sessionService,
            ChatSessionMapper sessionMapper,
            ChatMessageMapper messageMapper,
            PromptAssembler promptAssembler,
            AiStreamService aiStreamService,
            AiAdapterFactory adapterFactory,
            AiProviderMapper providerMapper,
            CancellationTokenRegistry tokenRegistry,
            UsageRecorder usageRecorder,
            TokenEstimator tokenEstimator,
            SettingService settingService,
            ObjectMapper objectMapper,
            TransactionTemplate transactionTemplate) {
        this.sessionService = sessionService;
        this.sessionMapper = sessionMapper;
        this.messageMapper = messageMapper;
        this.promptAssembler = promptAssembler;
        this.aiStreamService = aiStreamService;
        this.adapterFactory = adapterFactory;
        this.providerMapper = providerMapper;
        this.tokenRegistry = tokenRegistry;
        this.usageRecorder = usageRecorder;
        this.tokenEstimator = tokenEstimator;
        this.settingService = settingService;
        this.objectMapper = objectMapper;
        this.transactionTemplate = transactionTemplate;
    }

    /**
     * 流开始前的同步校验（必须在返回 SSE 响应**之前**调用）。
     *
     * <p>原因：一旦响应进入异步流，抛出的异常无法再被全局异常处理器映射成标准 JSON 错误体，
     * 客户端只会看到 500。因此把"重复 requestId / 会话不存在 / 供应商禁用 / 无凭据 /
     * 模型不存在"这些可预期错误全部前置。
     */
    public void preflight(ChatCompletionRequest request) {
        if (tokenRegistry.tryRegister(request.requestId()) == null) {
            throw new BusinessException(ErrorCode.COMMON_CONFLICT, "requestId 已被使用");
        }
        try {
            if (request.sessionId() != null) {
                sessionService.requireSession(request.sessionId());
            }
            adapterFactory.runtimeConfig(request.providerId(), request.modelKey());
        } catch (RuntimeException error) {
            // 校验失败必须释放占位，否则该 requestId 会被永久锁死
            tokenRegistry.complete(request.requestId());
            throw error;
        }
    }

    /** 流式执行；直接把 SSE 事件写入 {@code outputStream}。调用前必须先 {@link #preflight}。 */
    public void stream(ChatCompletionRequest request, OutputStream outputStream) {
        SseStreamWriter writer = new SseStreamWriter(outputStream, objectMapper);
        long startedAt = System.currentTimeMillis();

        // 适配器在取消时会"正常返回"（不发 Completed），因此必须自己监听令牌判定取消
        boolean[] cancelFlag = {false};
        var token = tokenRegistry.get(request.requestId());
        if (token != null) {
            token.onCancel(() -> cancelFlag[0] = true);
        }

        String providerCode = null;
        Long sessionId = null;
        Long assistantMessageId = null;
        StringBuilder content = new StringBuilder();
        StringBuilder reasoning = new StringBuilder();
        AiStreamEvent.Usage[] usageHolder = {null};
        boolean startSent = false;
        ScheduledExecutorService heartbeat = null;

        try {
            // 2) 会话与历史（历史必须在写入当前问题之前取）
            ChatSessionContext context = resolveSession(request);
            sessionId = context.sessionId();
            List<PromptAssembler.HistoryMessage> history = context.history();

            // 3) 供应商/模型/凭据校验（失败即抛，未开始写 SSE）
            var runtime = adapterFactory.runtimeConfig(request.providerId(), request.modelKey());
            providerCode = runtime.providerCode();

            // 4) 装配提示词
            AssembledPrompt assembled = promptAssembler.assemble(
                    request.systemPrompt() != null ? request.systemPrompt() : context.systemPrompt(),
                    request.promptCode() != null ? request.promptCode() : context.promptCode(),
                    request.scene() != null ? request.scene() : context.scene(),
                    request.question(), history, request.modelKey());

            // 5) 落库：用户消息 + assistant 占位
            long userMessageId = insertMessage(sessionId, "user", request.question(), "COMPLETED");
            assistantMessageId = insertMessage(sessionId, "assistant", "", "PENDING");
            messageMapper.updateStatus(assistantMessageId, "STREAMING");

            // 6) start 事件
            Map<String, Object> startData = new LinkedHashMap<>();
            startData.put("requestId", request.requestId());
            startData.put("sessionId", sessionId);
            startData.put("userMessageId", userMessageId);
            startData.put("assistantMessageId", assistantMessageId);
            writer.event("start", startData);
            startSent = true;

            // 7) 心跳（15s 注释行）
            heartbeat = startHeartbeat(writer);

            // 8) 流式调用
            AiChatRequest chatRequest = buildChatRequest(assembled, request);
            String finishReason = aiStreamService.stream(
                    request.requestId(), request.providerId(), request.modelKey(), chatRequest,
                    event -> {
                        if (event instanceof AiStreamEvent.TextDelta delta) {
                            content.append(delta.content());
                            writer.event("delta", Map.of("content", delta.content()));
                        } else if (event instanceof AiStreamEvent.ReasoningDelta delta) {
                            reasoning.append(delta.content());
                            writer.event("reasoning", Map.of("content", delta.content()));
                        } else if (event instanceof AiStreamEvent.Usage usage) {
                            usageHolder[0] = usage;
                        }
                    });

            long latency = System.currentTimeMillis() - startedAt;
            boolean cancelled = cancelFlag[0]
                    || AiStreamEvent.Completed.CANCELLED.equals(finishReason);

            // 9) 用量：无真实 usage 时按字符估算
            AiStreamEvent.Usage usage = usageHolder[0];
            if (usage == null) {
                usage = usageRecorder.estimate(assembled.systemPrompt() + request.question(),
                        content.toString());
            }

            // 10) 回填消息
            finalizeMessage(assistantMessageId, content.toString(), reasoning.toString(),
                    cancelled ? "CANCELLED" : "COMPLETED", usage, latency, null, null);
            usageRecorder.record(request.requestId(), sessionId, assistantMessageId, providerCode,
                    request.modelKey(), cancelled ? "CANCELLED" : "SUCCESS", 200, null, usage, latency);

            // 11) usage + done
            writer.event("usage", Map.of(
                    "promptTokens", usage.promptTokens(),
                    "completionTokens", usage.completionTokens(),
                    "totalTokens", usage.totalTokens()));
            Map<String, Object> doneData = new LinkedHashMap<>();
            doneData.put("assistantMessageId", assistantMessageId);
            doneData.put("finishReason", cancelled ? "cancelled" : finishReason);
            doneData.put("latencyMs", latency);
            writer.event("done", doneData);

            log.info("chat stream finished (cancelled={}, chars={}, estimatedUsage={})",
                    cancelled, content.length(), usage.estimated());

        } catch (SseStreamWriter.ClientDisconnectedException disconnected) {
            // 客户端断开：取消上游，消息标记 CANCELLED（保留已生成内容）
            tokenRegistry.cancel(request.requestId());
            if (assistantMessageId != null) {
                long latency = System.currentTimeMillis() - startedAt;
                finalizeMessage(assistantMessageId, content.toString(), reasoning.toString(),
                        "CANCELLED", usageHolder[0], latency, null, null);
                usageRecorder.record(request.requestId(), sessionId, assistantMessageId, providerCode,
                        request.modelKey(), "CANCELLED", null, null, usageHolder[0], latency);
            }
            log.info("sse client disconnected; upstream cancelled");
        } catch (BusinessException error) {
            long latency = System.currentTimeMillis() - startedAt;
            if (startSent) {
                // 流已开始：只能以 error 事件结束（不再发 done）
                if (assistantMessageId != null) {
                    finalizeMessage(assistantMessageId, content.toString(), reasoning.toString(),
                            "FAILED", usageHolder[0], latency, error.code().name(), error.getMessage());
                }
                usageRecorder.record(request.requestId(), sessionId, assistantMessageId, providerCode,
                        request.modelKey(), "FAILED", null, error.code().name(), usageHolder[0], latency);
                safeError(writer, error.code().name(), error.getMessage(), isRetryable(error.code()));
                // 已经发过 start：错误已通过 error 事件告知客户端，不能再抛（否则被 Servlet 当 500）
                return;
            }
            // 未开始写流：交给全局异常处理器转成标准 JSON 错误响应
            throw error;
        } catch (RuntimeException unexpected) {
            long latency = System.currentTimeMillis() - startedAt;
            log.warn("chat stream failed unexpectedly: {}", unexpected.getClass().getSimpleName());
            if (startSent) {
                if (assistantMessageId != null) {
                    finalizeMessage(assistantMessageId, content.toString(), reasoning.toString(),
                            "FAILED", usageHolder[0], latency,
                            ErrorCode.COMMON_INTERNAL_ERROR.name(), "内部错误");
                }
                usageRecorder.record(request.requestId(), sessionId, assistantMessageId, providerCode,
                        request.modelKey(), "FAILED", null, ErrorCode.COMMON_INTERNAL_ERROR.name(),
                        usageHolder[0], latency);
                safeError(writer, ErrorCode.COMMON_INTERNAL_ERROR.name(), "内部错误", false);
            } else {
                throw unexpected;
            }
        } finally {
            if (heartbeat != null) {
                heartbeat.shutdownNow();
            }
            tokenRegistry.complete(request.requestId());
            writer.close();
        }
    }

    /** 非流式：一次性返回完整 assistant 消息。 */
    public MessageResponse complete(ChatCompletionRequest request) {
        long startedAt = System.currentTimeMillis();
        Long sessionId = null;
        Long assistantMessageId = null;
        String providerCode = null;
        StringBuilder content = new StringBuilder();
        StringBuilder reasoning = new StringBuilder();
        AiStreamEvent.Usage[] usageHolder = {null};
        String finishReason = AiStreamEvent.Completed.STOP;

        try {
            ChatSessionContext context = resolveSession(request);
            sessionId = context.sessionId();
            var runtime = adapterFactory.runtimeConfig(request.providerId(), request.modelKey());
            providerCode = runtime.providerCode();

            AssembledPrompt assembled = promptAssembler.assemble(
                    request.systemPrompt() != null ? request.systemPrompt() : context.systemPrompt(),
                    request.promptCode() != null ? request.promptCode() : context.promptCode(),
                    request.scene() != null ? request.scene() : context.scene(),
                    request.question(), context.history(), request.modelKey());

            insertMessage(sessionId, "user", request.question(), "COMPLETED");
            assistantMessageId = insertMessage(sessionId, "assistant", "", "PENDING");
            messageMapper.updateStatus(assistantMessageId, "STREAMING");

            finishReason = aiStreamService.stream(
                    request.requestId(), request.providerId(), request.modelKey(),
                    buildChatRequest(assembled, request),
                    event -> {
                        if (event instanceof AiStreamEvent.TextDelta delta) {
                            content.append(delta.content());
                        } else if (event instanceof AiStreamEvent.ReasoningDelta delta) {
                            reasoning.append(delta.content());
                        } else if (event instanceof AiStreamEvent.Usage usage) {
                            usageHolder[0] = usage;
                        }
                    });

            long latency = System.currentTimeMillis() - startedAt;
            var cancelToken = tokenRegistry.get(request.requestId());
            boolean cancelled = (cancelToken != null && cancelToken.isCancelled())
                    || AiStreamEvent.Completed.CANCELLED.equals(finishReason);
            AiStreamEvent.Usage usage = usageHolder[0];
            if (usage == null) {
                usage = usageRecorder.estimate(assembled.systemPrompt() + request.question(),
                        content.toString());
            }
            finalizeMessage(assistantMessageId, content.toString(), reasoning.toString(),
                    cancelled ? "CANCELLED" : "COMPLETED", usage, latency, null, null);
            usageRecorder.record(request.requestId(), sessionId, assistantMessageId, providerCode,
                    request.modelKey(), cancelled ? "CANCELLED" : "SUCCESS", 200, null, usage, latency);

            ChatMessage saved = messageMapper.findById(assistantMessageId);
            return MessageService.toResponse(saved);
        } finally {
            tokenRegistry.complete(request.requestId());
        }
    }

    /** 取消（API.md §5.8.3）。 */
    public boolean cancel(String requestId) {
        if (requestId == null || requestId.isBlank()) {
            throw new BusinessException(ErrorCode.COMMON_VALIDATION_FAILED, "requestId 不能为空");
        }
        if (tokenRegistry.get(requestId) == null) {
            throw new BusinessException(ErrorCode.COMMON_NOT_FOUND, "该请求不存在或已结束");
        }
        return tokenRegistry.cancel(requestId);
    }

    // ------------------------------------------------------------------

    /** 会话上下文：id + 历史 + 会话级偏好。 */
    private record ChatSessionContext(
            long sessionId, List<PromptAssembler.HistoryMessage> history,
            String scene, String promptCode, String systemPrompt) {
    }

    private ChatSessionContext resolveSession(ChatCompletionRequest request) {
        long sessionId;
        String scene;
        String promptCode;
        String systemPrompt;
        List<PromptAssembler.HistoryMessage> history = new ArrayList<>();

        if (request.sessionId() == null) {
            // 自动建会话：标题取问题前 30 字
            String title = autoTitle(request.question());
            SessionResponse created = sessionService.create(new com.interviewcopilot.chat.dto.SessionCreateRequest(
                    title, request.scene(), request.providerId(), request.modelKey(), request.promptCode()));
            sessionId = created.id();
            scene = created.scene();
            promptCode = created.promptCode();
            systemPrompt = null;
        } else {
            sessionId = request.sessionId();
            sessionService.requireSession(sessionId);
            var session = sessionMapper.findById(sessionId);
            scene = session.getScene();
            promptCode = session.getPromptCode();
            systemPrompt = session.getSystemPrompt();
            // 历史：最近 N 条 COMPLETED（当前问题尚未写入，不会重复）
            int limit = contextLimit();
            for (ChatMessage message : messageMapper.listRecentCompleted(sessionId, limit)) {
                history.add(new PromptAssembler.HistoryMessage(
                        message.getSeq() == null ? 0 : message.getSeq(),
                        message.getRole(), message.getContent()));
            }
        }
        return new ChatSessionContext(sessionId, history, scene, promptCode, systemPrompt);
    }

    private int contextLimit() {
        String value = settingService.get(SettingKeys.CHAT_CONTEXT_MESSAGE_LIMIT);
        try {
            return Math.min(100, Math.max(1, Integer.parseInt(value)));
        } catch (NumberFormatException ignored) {
            return 20;
        }
    }

    static String autoTitle(String question) {
        if (question == null || question.isBlank()) {
            return "新会话";
        }
        String trimmed = question.trim().replaceAll("\\s+", " ");
        return trimmed.length() <= AUTO_TITLE_MAX_CHARS
                ? trimmed
                : trimmed.substring(0, AUTO_TITLE_MAX_CHARS);
    }

    private AiChatRequest buildChatRequest(AssembledPrompt assembled, ChatCompletionRequest request) {
        List<AiChatRequest.ChatMessage> messages = new ArrayList<>();
        if (assembled.systemPrompt() != null && !assembled.systemPrompt().isBlank()) {
            messages.add(AiChatRequest.ChatMessage.system(assembled.systemPrompt()));
        }
        for (AssembledPrompt.ChatTurn turn : assembled.messages()) {
            messages.add(new AiChatRequest.ChatMessage(turn.role(), turn.content()));
        }
        messages.add(AiChatRequest.ChatMessage.user(assembled.question()));
        return new AiChatRequest(messages, request.temperature(), request.maxOutputTokens(), true);
    }

    private long insertMessage(long sessionId, String role, String content, String status) {
        return transactionTemplate.execute(tx -> {
            ChatMessage message = new ChatMessage();
            message.setSessionId(sessionId);
            message.setSeq(messageMapper.nextSeq(sessionId));
            message.setRole(role);
            message.setContent(content == null ? "" : content);
            message.setStatus(status);
            messageMapper.insert(message);
            sessionMapper.refreshCounters(sessionId);
            return message.getId();
        });
    }

    private void finalizeMessage(
            long messageId, String content, String reasoning, String status,
            AiStreamEvent.Usage usage, long latencyMs, String errorCode, String errorMessage) {
        try {
            transactionTemplate.executeWithoutResult(tx -> {
                messageMapper.updateResult(
                        messageId, content, reasoning.isBlank() ? null : reasoning, status,
                        usage == null ? null : usage.promptTokens(),
                        usage == null ? null : usage.completionTokens(),
                        (int) Math.max(0, latencyMs), errorCode, errorMessage);
                ChatMessage message = messageMapper.findById(messageId);
                if (message != null && message.getSessionId() != null) {
                    sessionMapper.refreshCounters(message.getSessionId());
                }
            });
        } catch (RuntimeException error) {
            log.warn("finalize chat message failed: {}", error.getClass().getSimpleName());
        }
    }

    private ScheduledExecutorService startHeartbeat(SseStreamWriter writer) {
        ScheduledExecutorService scheduler = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread thread = new Thread(r, "icp-sse-heartbeat");
            thread.setDaemon(true);
            return thread;
        });
        ScheduledFuture<?> future = scheduler.scheduleAtFixedRate(() -> {
            try {
                writer.ping();
            } catch (RuntimeException ignored) {
                // 写失败由主流处理
            }
        }, SSE_HEARTBEAT_SECONDS, SSE_HEARTBEAT_SECONDS, TimeUnit.SECONDS);
        if (future.isCancelled()) {
            scheduler.shutdownNow();
        }
        return scheduler;
    }

    private static void safeError(SseStreamWriter writer, String code, String message, boolean retryable) {
        try {
            Map<String, Object> data = new LinkedHashMap<>();
            data.put("code", code);
            data.put("message", message == null ? "调用失败" : message);
            data.put("retryable", retryable);
            writer.event("error", data);
        } catch (RuntimeException ignored) {
            // 客户端已断开，无需再报
        }
    }

    private static boolean isRetryable(ErrorCode code) {
        return code == ErrorCode.AI_PROVIDER_CONNECT_FAILED
                || code == ErrorCode.AI_PROVIDER_RATE_LIMITED
                || code == ErrorCode.AI_PROVIDER_TIMEOUT
                || code == ErrorCode.AI_STREAM_INTERRUPTED;
    }

    /** 供测试：当前是否仍有活跃请求。 */
    public int activeRequests() {
        return tokenRegistry.activeCount();
    }

    /** 估算 token（供测试与外部诊断）。 */
    public int estimateTokens(String text) {
        return tokenEstimator.estimate(text);
    }

    /** 供应商 code（仅用于日志/测试断言，不暴露给前端）。 */
    String providerCodeOf(long providerId) {
        var provider = providerMapper.findById(providerId);
        return provider == null ? null : provider.getCode();
    }
}
