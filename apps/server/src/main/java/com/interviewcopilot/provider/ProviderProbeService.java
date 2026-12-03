package com.interviewcopilot.provider;

import java.util.List;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicReference;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import com.interviewcopilot.ai.AiAdapterFactory;
import com.interviewcopilot.ai.adapter.AiProtocolAdapter;
import com.interviewcopilot.ai.adapter.model.AiProviderException;
import com.interviewcopilot.ai.adapter.model.ProbeResult;
import com.interviewcopilot.ai.adapter.model.ProviderRuntimeConfig;
import com.interviewcopilot.common.error.BusinessException;
import com.interviewcopilot.common.error.ErrorCode;
import com.interviewcopilot.provider.dto.ProviderProbeResponse;

/**
 * 供应商连通性探测服务（TASK-023，API.md §5.3.6）。
 *
 * <p>调用链：
 * <pre>
 * ProviderController#test(id)
 *   → ProviderProbeService#probe(id)
 *     → AiAdapterFactory#runtimeConfig(id, null)   // 读 provider + 解密 key
 *     → AiAdapterFactory#adapterFor(protocol)      // 按协议选适配器
 *     → AiProtocolAdapter#testConnection(cfg)      // 适配器内部优先 /models
 * </pre>
 *
 * <p>**独立超时**：任务卡要求探针有独立超时（整体 30 s），不占用对话的 300 s。
 * 由于 {@code AiProtocolAdapter} 是冻结的 SPI（不接受额外超时参数），这里用
 * "有界 Future + 超时取消"在外层兜底：超时即返回 {@code AI_PROVIDER_TIMEOUT}，
 * 不会挂起 5 分钟。适配器自身的连接/首包超时仍然生效（更早触发）。
 *
 * <p>**不产生副作用**：不写 {@code chat_message}、不写 {@code ai_call_log}、不落库。
 */
@Service
public class ProviderProbeService {

    private static final Logger log = LoggerFactory.getLogger(ProviderProbeService.class);

    private final AiAdapterFactory adapterFactory;
    private final long probeTimeoutMs;

    public ProviderProbeService(
            AiAdapterFactory adapterFactory,
            @Value("${app.ai.probe-timeout-ms:30000}") long probeTimeoutMs) {
        this.adapterFactory = adapterFactory;
        this.probeTimeoutMs = probeTimeoutMs > 0 ? probeTimeoutMs : 30_000L;
    }

    /**
     * 探测指定供应商。
     *
     * @return {@code {ok, latencyMs, models?}}
     * @throws BusinessException 供应商不存在/禁用、无凭据、鉴权失败、网络失败、超时、上游不可解析
     */
    public ProviderProbeResponse probe(long providerId) {
        // 1) 装配运行时配置（含解密后的 Key；失败时抛 CONFIG_KEY_UNAVAILABLE / NOT_FOUND / DISABLED）
        ProviderRuntimeConfig cfg = adapterFactory.runtimeConfig(providerId, null);
        // 2) 按协议选适配器（未注册 → AI_PROVIDER_BAD_RESPONSE）
        AiProtocolAdapter adapter = adapterFactory.adapterFor(cfg.protocol());

        long startedAt = System.currentTimeMillis();
        ProbeResult result = invokeWithTimeout(adapter, cfg);
        long latency = Math.max(0L, System.currentTimeMillis() - startedAt);

        // 适配器返回的 latency 更贴近上游往返；两者取其一即可，这里以本层测量为准并下界兜底
        long reported = result.latencyMs() > 0 ? result.latencyMs() : latency;

        if (!result.ok()) {
            // "网络可达但结论异常"的边缘情况（API.md：ok=false 仅用于此）
            return new ProviderProbeResponse(false, reported, null);
        }

        List<String> models = result.modelKeys().isEmpty() ? null : List.copyOf(result.modelKeys());
        log.info("provider probe ok (latencyMs={}, models={})", reported,
                models == null ? 0 : models.size());
        return ProviderProbeResponse.ok(reported, models);
    }

    /** 以独立超时执行一次探针；超时/异常统一转换为稳定错误码。 */
    private ProbeResult invokeWithTimeout(AiProtocolAdapter adapter, ProviderRuntimeConfig cfg) {
        ExecutorService executor = Executors.newSingleThreadExecutor(r -> {
            Thread thread = new Thread(r, "icp-provider-probe");
            thread.setDaemon(true);
            return thread;
        });
        AtomicReference<AiProviderException> providerError = new AtomicReference<>();
        try {
            Future<ProbeResult> future = executor.submit(() -> {
                try {
                    return adapter.testConnection(cfg);
                } catch (AiProviderException error) {
                    providerError.set(error);
                    return null;
                }
            });

            ProbeResult result;
            try {
                result = future.get(probeTimeoutMs, TimeUnit.MILLISECONDS);
            } catch (TimeoutException timeout) {
                future.cancel(true);
                log.warn("provider probe timeout (limitMs={})", probeTimeoutMs);
                throw new BusinessException(ErrorCode.AI_PROVIDER_TIMEOUT, "连通性测试超时");
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                throw new BusinessException(ErrorCode.AI_PROVIDER_TIMEOUT, "连通性测试被中断");
            } catch (ExecutionException failure) {
                Throwable cause = failure.getCause();
                if (cause instanceof AiProviderException aiError) {
                    throw new BusinessException(aiError.errorCode(), aiError.errorCode().defaultMessage());
                }
                log.warn("provider probe failed: {}", cause == null ? "unknown" : cause.getClass().getSimpleName());
                throw new BusinessException(ErrorCode.AI_PROVIDER_CONNECT_FAILED, "连通性测试失败");
            }

            if (providerError.get() != null) {
                AiProviderException error = providerError.get();
                log.warn("provider probe failed: {}", error.summary());
                throw new BusinessException(error.errorCode(), error.errorCode().defaultMessage());
            }
            if (result == null) {
                throw new BusinessException(ErrorCode.AI_PROVIDER_BAD_RESPONSE, "上游未返回有效探测结果");
            }
            return result;
        } finally {
            executor.shutdownNow();
        }
    }
}
