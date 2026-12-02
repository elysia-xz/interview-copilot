package com.interviewcopilot.provider.spi;

import java.util.List;

/**
 * 远端模型目录发现端口（TASK-018 定义，TASK-020–022 的适配器实现）。
 *
 * <p>为什么单独定义端口而不是直接用 TASK-019 的 {@code AiProtocolAdapter}：
 * 本任务只需要"列出远端模型"这一能力，先以最小接口解耦，TASK-019 建立统一适配器后
 * 由适配器实现本端口（或在 TASK-023 中替换为适配器委托），避免提前锁定适配器签名。
 *
 * <p>实现方约定：
 * <ul>
 *   <li>上游 401/403 → {@code AI_PROVIDER_AUTH_FAILED}；</li>
 *   <li>不可解析/协议不支持模型列表 → {@code AI_PROVIDER_BAD_RESPONSE}；</li>
 *   <li>网络不可达 → {@code AI_PROVIDER_CONNECT_FAILED}；超时 → {@code AI_PROVIDER_TIMEOUT}；</li>
 *   <li>**不得**在异常信息中携带 API Key。</li>
 * </ul>
 */
public interface RemoteModelDiscovery {

    /**
     * 拉取指定供应商的远端模型列表。
     *
     * @param providerId 供应商主键
     * @return 远端模型（可能为空列表，不为 {@code null}）
     */
    List<RemoteModelInfo> listModels(long providerId);
}
