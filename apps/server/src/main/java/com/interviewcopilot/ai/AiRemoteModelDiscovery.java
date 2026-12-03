package com.interviewcopilot.ai;

import java.util.ArrayList;
import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Component;

import com.interviewcopilot.ai.adapter.AiProtocolAdapter;
import com.interviewcopilot.ai.adapter.model.AiProviderException;
import com.interviewcopilot.ai.adapter.model.ProviderRuntimeConfig;
import com.interviewcopilot.ai.adapter.model.RemoteModel;
import com.interviewcopilot.common.error.BusinessException;
import com.interviewcopilot.provider.spi.RemoteModelDiscovery;
import com.interviewcopilot.provider.spi.RemoteModelInfo;

/**
 * 把 AI 适配器层的 {@code listModels} 桥接为 provider 层的模型发现端口（TASK-023）。
 *
 * <p>存在意义：TASK-018 定义了 {@link RemoteModelDiscovery} 端口，但当时没有真实实现
 * （只有返回 502 的 {@link com.interviewcopilot.provider.spi.UnavailableModelDiscovery}）。
 * 本类用 {@link AiAdapterFactory} 按供应商协议取适配器，从而让"同步模型"端点
 * 真正走 OpenAI 兼容 / Anthropic / Gemini 三种协议。
 *
 * <p>**错误传播**：适配器抛出的 {@link AiProviderException} 统一转换为
 * {@link BusinessException}（保留同一稳定错误码），供上层 REST 层原样映射 HTTP 状态。
 *
 * <p>**唯一实现**：本类取代 TASK-018 的占位实现（{@code UnavailableModelDiscovery} 已删除），
 * 避免同一端口存在两个 Bean 导致注入歧义。
 */
@Component
public class AiRemoteModelDiscovery implements RemoteModelDiscovery {

    private static final Logger log = LoggerFactory.getLogger(AiRemoteModelDiscovery.class);

    private final AiAdapterFactory adapterFactory;

    public AiRemoteModelDiscovery(AiAdapterFactory adapterFactory) {
        this.adapterFactory = adapterFactory;
    }

    @Override
    public List<RemoteModelInfo> listModels(long providerId) {
        // 同步只需要供应商级配置（模型参数与本次同步无关，故 modelKey 传 null）
        ProviderRuntimeConfig cfg = adapterFactory.runtimeConfig(providerId, null);
        AiProtocolAdapter adapter = adapterFactory.adapterFor(cfg.protocol());

        List<RemoteModel> remote;
        try {
            remote = adapter.listModels(cfg);
        } catch (AiProviderException error) {
            log.warn("remote model discovery failed: {}", error.summary());
            throw new BusinessException(error.errorCode(), error.errorCode().defaultMessage());
        }
        if (remote == null) {
            return List.of();
        }

        List<RemoteModelInfo> result = new ArrayList<>(remote.size());
        for (RemoteModel model : remote) {
            result.add(new RemoteModelInfo(
                    model.modelKey(), model.displayName(),
                    model.contextWindow(), model.maxOutputTokens()));
        }
        return result;
    }
}
