package com.interviewcopilot.provider.spi;

import java.util.List;

import com.interviewcopilot.common.error.BusinessException;
import com.interviewcopilot.common.error.ErrorCode;

/**
 * 默认的"模型发现"实现（TASK-018 占位）。
 *
 * <p>真实实现由 TASK-020–022 的三协议适配器提供；在它们接入之前，同步端点应返回
 * 明确的可读错误，而不是静默返回空列表（避免用户误以为"远端确实没有模型"）。
 *
 * <p>注册方式见 {@link ModelDiscoveryConfig}：使用 {@code @Bean + @ConditionalOnMissingBean}，
 * 一旦适配器提供实现，本 Bean 自动让位。
 */
public class UnavailableModelDiscovery implements RemoteModelDiscovery {

    @Override
    public List<RemoteModelInfo> listModels(long providerId) {
        throw new BusinessException(
                ErrorCode.AI_PROVIDER_BAD_RESPONSE,
                "当前版本尚未接入模型列表能力，请手工添加模型（后续版本支持自动同步）");
    }
}
