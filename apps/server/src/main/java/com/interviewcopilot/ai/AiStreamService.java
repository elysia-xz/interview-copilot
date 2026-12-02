package com.interviewcopilot.ai;

import java.util.function.Consumer;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import com.interviewcopilot.ai.adapter.AiProtocolAdapter;
import com.interviewcopilot.ai.adapter.model.AiChatRequest;
import com.interviewcopilot.ai.adapter.model.AiProviderException;
import com.interviewcopilot.ai.adapter.model.AiStreamEvent;
import com.interviewcopilot.ai.adapter.model.CancellationToken;
import com.interviewcopilot.ai.adapter.model.ProviderRuntimeConfig;
import com.interviewcopilot.common.error.BusinessException;

/**
 * 流式对话编排（TASK-019 骨架；SSE 与持久化在 TASK-027 接入）。
 *
 * <p>本类负责**统一策略**，适配器只关心协议本身：
 * <ul>
 *   <li>通过 {@link AiAdapterFactory} 装配配置并选择适配器；</li>
 *   <li>应用 {@link RetryPolicy}：仅"未产生 delta 且可重试"时重试，退避按策略计算；</li>
 *   <li>把 {@link AiProviderException} 归一化为业务异常，保证上层只看到稳定错误码；</li>
 *   <li>结束时（成功/失败/取消）注销 {@link CancellationTokenRegistry} 中的令牌。</li>
 * </ul>
 *
 * <p>**不在此处做持久化与 SSE 写出**，避免与 TASK-027 职责重叠。
 */
@Service
public class AiStreamService {

    private static final Logger log = LoggerFactory.getLogger(AiStreamService.class);

    private final AiAdapterFactory adapterFactory;
    private final RetryPolicy retryPolicy;
    private final CancellationTokenRegistry tokenRegistry;

    public AiStreamService(
            AiAdapterFactory adapterFactory,
            RetryPolicy retryPolicy,
            CancellationTokenRegistry tokenRegistry) {
        this.adapterFactory = adapterFactory;
        this.retryPolicy = retryPolicy;
        this.tokenRegistry = tokenRegistry;
    }

    /**
     * 执行一次流式调用。
     *
     * @param requestId 幂等/取消标识（同时用于注册取消令牌）
     * @param providerId 供应商
     * @param modelKey  模型
     * @param request   统一请求
     * @param sink      事件回调
     * @return 结束原因（{@code stop|length|cancelled}）
     * @throws BusinessException 供应商/模型/凭据错误或上游错误（已归一化）
     */
    public String stream(
            String requestId,
            long providerId,
            String modelKey,
            AiChatRequest request,
            Consumer<AiStreamEvent> sink) {

        ProviderRuntimeConfig cfg = adapterFactory.runtimeConfig(providerId, modelKey);
        AiProtocolAdapter adapter = adapterFactory.adapterFor(cfg.protocol());
        CancellationToken token = tokenRegistry.register(requestId);

        try {
            return executeWithRetry(adapter, cfg, request, sink, token);
        } finally {
            tokenRegistry.complete(requestId);
        }
    }

    private String executeWithRetry(
            AiProtocolAdapter adapter,
            ProviderRuntimeConfig cfg,
            AiChatRequest request,
            Consumer<AiStreamEvent> sink,
            CancellationToken token) {

        // 记录"是否已产生 delta"：一旦产生，后续失败不再重试（避免内容重复）
        boolean[] producedDelta = {false};
        Consumer<AiStreamEvent> guardedSink = event -> {
            if (event instanceof AiStreamEvent.TextDelta || event instanceof AiStreamEvent.ReasoningDelta) {
                producedDelta[0] = true;
            }
            sink.accept(event);
        };

        int attempt = 0;
        while (true) {
            try {
                adapter.streamChat(cfg, request, guardedSink, token);
                return producedDelta[0] ? AiStreamEvent.Completed.STOP : AiStreamEvent.Completed.STOP;
            } catch (AiProviderException error) {
                if (token.isCancelled()) {
                    log.info("ai stream cancelled (requestId set, attempt={})", attempt);
                    return AiStreamEvent.Completed.CANCELLED;
                }
                if (!retryPolicy.shouldRetry(error, producedDelta[0], attempt)) {
                    log.warn("ai stream failed: {}", error.summary());
                    throw error.toBusinessException();
                }
                long delay = retryPolicy.delayMillis(error, attempt);
                attempt++;
                log.warn("ai stream retrying (attempt={}, delayMs={}, {})", attempt, delay, error.summary());
                if (!sleep(delay)) {
                    return AiStreamEvent.Completed.CANCELLED;
                }
            }
        }
    }

    /** 可被取消打断的等待；返回 {@code false} 表示被中断。 */
    private static boolean sleep(long millis) {
        try {
            Thread.sleep(Math.max(0L, millis));
            return true;
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            return false;
        }
    }
}
