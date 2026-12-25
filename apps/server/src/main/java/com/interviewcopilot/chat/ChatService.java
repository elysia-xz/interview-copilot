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
import com.interviewcopilot.evidence.AnswerClaimCheck;
import com.interviewcopilot.evidence.AnswerMode;
import com.interviewcopilot.evidence.AnswerPayloadParser;
import com.interviewcopilot.evidence.AnswerStatus;
import com.interviewcopilot.evidence.AnswerVerification;
import com.interviewcopilot.evidence.AnswerVerificationService;
import com.interviewcopilot.evidence.EvidenceCoverage;
import com.interviewcopilot.evidence.EvidenceFact;
import com.interviewcopilot.evidence.EvidencePromptAssembler;
import com.interviewcopilot.evidence.EvidenceRetrievalService;
import com.interviewcopilot.evidence.EvidenceSet;
import com.interviewcopilot.evidence.JobRequirementEvidence;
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
    /** 结构化回答无法解析/核查失败时追加的降级提示（TASK-080）。 */
    private static final String DEGRADED_NOTICE =
            "\n\n> 注意：本次回答未能完成证据校验，已降级为纯文本展示，请自行核对内容。";
    private static final int STREAM_CHUNK_CHARS = 300;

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
    private final EvidenceRetrievalService evidenceRetrievalService;
    private final EvidencePromptAssembler evidencePromptAssembler;
    private final AnswerVerificationService answerVerificationService;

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
            TransactionTemplate transactionTemplate,
            EvidenceRetrievalService evidenceRetrievalService,
            EvidencePromptAssembler evidencePromptAssembler,
            AnswerVerificationService answerVerificationService) {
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
        this.evidenceRetrievalService = evidenceRetrievalService;
        this.evidencePromptAssembler = evidencePromptAssembler;
        this.answerVerificationService = answerVerificationService;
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
            // TASK-080：证据化问答的可选字段校验（必须在 SSE 开始前完成，才能返回标准错误体）
            if (request.jobId() != null && request.resumeId() == null) {
                throw validation("jobId", "提供 jobId 时必须同时提供 resumeId");
            }
            if (request.resumeId() != null) {
                if (request.resumeId() <= 0) {
                    throw validation("resumeId", "resumeId 须为正整数");
                }
                if (request.jobId() != null && request.jobId() <= 0) {
                    throw validation("jobId", "jobId 须为正整数");
                }
                resolveAnswerMode(request);
                evidenceRetrievalService.validateTargets(request.resumeId(), request.jobId());
            } else if (request.answerMode() != null && !request.answerMode().isBlank()) {
                // 未提供 resumeId 时保持 V0.1 行为，但仍拒绝非法模式值，避免静默误用
                resolveAnswerMode(request);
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

            // 4) 装配提示词（TASK-080：提供 resumeId 时走证据化三区 Prompt）
            boolean evidenceMode = request.resumeId() != null;
            AnswerMode answerMode = resolveAnswerMode(request);
            EvidenceSet evidence = null;
            AssembledPrompt assembled;
            if (evidenceMode) {
                evidence = evidenceRetrievalService.retrieve(
                        request.question(), request.resumeId(), request.jobId(), null);
                assembled = evidencePromptAssembler.assemble(
                        evidence, request.question(), answerMode.name());
            } else {
                assembled = promptAssembler.assemble(
                        request.systemPrompt() != null ? request.systemPrompt() : context.systemPrompt(),
                        request.promptCode() != null ? request.promptCode() : context.promptCode(),
                        request.scene() != null ? request.scene() : context.scene(),
                        request.question(), history, request.modelKey());
            }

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
            if (evidenceMode) {
                startData.put("answerMode", answerMode.name());
                // D6：本次实际发送给模型的个人事实/岗位要求范围（供 UI“发送范围”查看）
                startData.put("sendScope", buildSendScope(evidence, request, answerMode));
            }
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
                            // 证据化模式：模型输出是 JSON，需先核查再输出 answerMarkdown；
                            // 因此先缓冲，结束时一次性发送（V0.1 路径仍逐 delta 转发）
                            if (!evidenceMode) {
                                writer.event("delta", Map.of("content", delta.content()));
                            }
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

            // 10) 证据化回答：核查 + 引用落库 + 输出 answerMarkdown（V0.1 保持原逻辑）
            String displayContent = content.toString();
            EvidenceOutcome outcome = null;
            if (evidenceMode) {
                if (cancelled) {
                    // 中途取消时内容可能是不完整 JSON，不做强制解析，原样展示
                    emitAnswerChunks(writer, displayContent);
                } else {
                    outcome = resolveEvidenceOutcome(
                            content.toString(), request.resumeId(), assistantMessageId, answerMode);
                    displayContent = outcome.displayContent();
                    emitAnswerChunks(writer, displayContent);
                }
            }

            // 11) 回填消息
            finalizeMessage(assistantMessageId, displayContent, reasoning.toString(),
                    cancelled ? "CANCELLED" : "COMPLETED", usage, latency, null, null);
            usageRecorder.record(request.requestId(), sessionId, assistantMessageId, providerCode,
                    request.modelKey(), cancelled ? "CANCELLED" : "SUCCESS", 200, null, usage, latency);

            // 12) usage + done
            writer.event("usage", Map.of(
                    "promptTokens", usage.promptTokens(),
                    "completionTokens", usage.completionTokens(),
                    "totalTokens", usage.totalTokens()));
            Map<String, Object> doneData = new LinkedHashMap<>();
            doneData.put("assistantMessageId", assistantMessageId);
            doneData.put("finishReason", cancelled ? "cancelled" : finishReason);
            doneData.put("latencyMs", latency);
            if (outcome != null) {
                doneData.putAll(answerDoneFields(outcome));
                doneData.put("evidence", buildEvidenceList(evidence, outcome.usedFactIds()));
            }
            writer.event("done", doneData);

            log.info("chat stream finished (cancelled={}, evidenceMode={}, chars={}, estimatedUsage={})",
                    cancelled, evidenceMode, displayContent.length(), usage.estimated());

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

            boolean evidenceMode = request.resumeId() != null;
            AnswerMode answerMode = resolveAnswerMode(request);
            EvidenceSet evidence = null;
            AssembledPrompt assembled;
            if (evidenceMode) {
                evidence = evidenceRetrievalService.retrieve(
                        request.question(), request.resumeId(), request.jobId(), null);
                assembled = evidencePromptAssembler.assemble(
                        evidence, request.question(), answerMode.name());
            } else {
                assembled = promptAssembler.assemble(
                        request.systemPrompt() != null ? request.systemPrompt() : context.systemPrompt(),
                        request.promptCode() != null ? request.promptCode() : context.promptCode(),
                        request.scene() != null ? request.scene() : context.scene(),
                        request.question(), context.history(), request.modelKey());
            }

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
            String displayContent = content.toString();
            if (evidenceMode && !cancelled) {
                EvidenceOutcome outcome = resolveEvidenceOutcome(
                        content.toString(), request.resumeId(), assistantMessageId, answerMode);
                displayContent = outcome.displayContent();
            }
            finalizeMessage(assistantMessageId, displayContent, reasoning.toString(),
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

    // ------------------------------------------------------------------
    // TASK-080：证据化问答辅助
    // ------------------------------------------------------------------

    /** 证据化回答的核验结果（stream / complete 共用）。 */
    private record EvidenceOutcome(
            String displayContent,
            AnswerStatus status,
            boolean degraded,
            List<Long> usedFactIds,
            List<String> gaps,
            List<String> followUps,
            List<AnswerClaimCheck> claims) {
    }

    private static AnswerMode resolveAnswerMode(ChatCompletionRequest request) {
        String raw = request.answerMode();
        if (raw == null || raw.isBlank()) {
            return AnswerMode.STANDARD;
        }
        try {
            return AnswerMode.parse(raw);
        } catch (IllegalArgumentException error) {
            throw validation("answerMode", "answerMode 须为 CONCISE、STANDARD、DEEP、STAR 或 PRINCIPLE");
        }
    }

    private static BusinessException validation(String field, String message) {
        return new BusinessException(ErrorCode.COMMON_VALIDATION_FAILED, "参数校验失败",
                Map.of("fields", List.of(Map.of("field", field, "message", message))));
    }

    /**
     * 解析 + 核查 + 引用落库。
     *
     * <p>结构化输出无法解析或核查过程异常时按 ADR-022 降级为纯文本，并强制标记
     * `UNSUPPORTED`/`degraded`（绝不把未校验内容当作 SUPPORTED）。
     */
    private EvidenceOutcome resolveEvidenceOutcome(
            String raw, long resumeId, long assistantMessageId, AnswerMode mode) {
        try {
            AnswerVerification verification = answerVerificationService.verifyAndPersist(
                    raw, resumeId, assistantMessageId, mode);
            return new EvidenceOutcome(
                    verification.answerMarkdown(),
                    verification.status(),
                    false,
                    verification.usedFactIds(),
                    verification.gaps(),
                    verification.followUps(),
                    verification.claims());
        } catch (AnswerPayloadParser.InvalidAnswerPayloadException invalid) {
            log.warn("structured answer invalid; falling back to plain text");
            return degradedOutcome(raw, "模型返回的结构化回答无法解析，已按纯文本降级展示（未通过证据校验）");
        } catch (RuntimeException error) {
            log.warn("answer verification failed; falling back to plain text: {}",
                    error.getClass().getSimpleName());
            return degradedOutcome(raw, "事实核查未完成，已按纯文本降级展示（未通过证据校验）");
        }
    }

    private static EvidenceOutcome degradedOutcome(String raw, String gap) {
        String plain = (raw == null ? "" : raw) + DEGRADED_NOTICE;
        return new EvidenceOutcome(
                plain, AnswerStatus.UNSUPPORTED, true, List.of(), List.of(gap), List.of(), List.of());
    }

    private static void emitAnswerChunks(SseStreamWriter writer, String markdown) {
        if (markdown == null || markdown.isEmpty()) {
            return;
        }
        int index = 0;
        while (index < markdown.length()) {
            int end = Math.min(markdown.length(), index + STREAM_CHUNK_CHARS);
            if (end < markdown.length() && Character.isHighSurrogate(markdown.charAt(end - 1))) {
                end -= 1;
            }
            if (end <= index) {
                end = Math.min(markdown.length(), index + STREAM_CHUNK_CHARS);
            }
            writer.event("delta", Map.of("content", markdown.substring(index, end)));
            index = end;
        }
    }

    private static Map<String, Object> answerDoneFields(EvidenceOutcome outcome) {
        Map<String, Object> fields = new LinkedHashMap<>();
        fields.put("answerStatus", outcome.status().name());
        fields.put("degraded", outcome.degraded());
        fields.put("usedFactIds", outcome.usedFactIds());
        fields.put("gaps", outcome.gaps());
        fields.put("followUps", outcome.followUps());
        List<Map<String, Object>> claims = new ArrayList<>();
        for (AnswerClaimCheck check : outcome.claims()) {
            Map<String, Object> claim = new LinkedHashMap<>();
            claim.put("text", check.text());
            claim.put("factId", check.factId());
            claim.put("kind", check.kind() == null ? null : check.kind().name());
            claim.put("support", check.support() == null ? null : check.support().name());
            claim.put("reason", check.reason());
            claim.put("stripped", check.stripped());
            claims.add(claim);
        }
        fields.put("claims", claims);
        return fields;
    }

    private static Map<String, Object> buildSendScope(
            EvidenceSet evidence, ChatCompletionRequest request, AnswerMode mode) {
        Map<String, Object> scope = new LinkedHashMap<>();
        scope.put("resumeId", request.resumeId());
        scope.put("jobId", request.jobId());
        scope.put("answerMode", mode.name());
        scope.put("facts", buildEvidenceList(evidence, null));
        List<Map<String, Object>> requirements = new ArrayList<>();
        if (evidence != null && evidence.jobRequirements() != null) {
            for (JobRequirementEvidence requirement : evidence.jobRequirements()) {
                if (requirement == null) {
                    continue;
                }
                Map<String, Object> item = new LinkedHashMap<>();
                item.put("requirementId", requirement.id());
                item.put("category", requirement.category());
                item.put("skill", requirement.skill());
                item.put("level", requirement.level());
                item.put("evidenceHint", requirement.evidenceHint());
                requirements.add(item);
            }
        }
        scope.put("jobRequirements", requirements);
        if (evidence != null && evidence.coverage() != null) {
            EvidenceCoverage coverage = evidence.coverage();
            Map<String, Object> map = new LinkedHashMap<>();
            map.put("fts5", coverage.fts5());
            map.put("usedFts", coverage.usedFts());
            map.put("topK", coverage.topK());
            map.put("keywordCount", coverage.keywordCount());
            map.put("candidateCount", coverage.candidateCount());
            map.put("returnedCount", coverage.returnedCount());
            map.put("droppedByTopK", coverage.droppedByTopK());
            map.put("droppedByBudget", coverage.droppedByBudget());
            map.put("budgetTokens", coverage.budgetTokens());
            map.put("usedTokens", coverage.usedTokens());
            map.put("jobRequirementCount", coverage.jobRequirementCount());
            map.put("hasEvidence", coverage.hasEvidence());
            scope.put("coverage", map);
        }
        scope.put("generalKnowledgeInstruction", "区3 仅使用模型通用知识；不得表述为用户经历。");
        return scope;
    }

    private static List<Map<String, Object>> buildEvidenceList(
            EvidenceSet evidence, List<Long> usedFactIds) {
        List<Map<String, Object>> facts = new ArrayList<>();
        if (evidence == null || evidence.facts() == null) {
            return facts;
        }
        for (EvidenceFact fact : evidence.facts()) {
            if (fact == null) {
                continue;
            }
            Map<String, Object> map = new LinkedHashMap<>();
            map.put("factId", fact.id());
            map.put("content", fact.content());
            map.put("excerpt", fact.excerpt());
            map.put("projectName", fact.projectName());
            map.put("category", fact.category());
            map.put("sourceType", fact.sourceType());
            map.put("confirmStatus", fact.confirmStatus());
            if (usedFactIds != null) {
                map.put("used", usedFactIds.contains(fact.id()));
            }
            facts.add(map);
        }
        return facts;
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
