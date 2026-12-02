package com.interviewcopilot.ai.adapter;

import java.util.List;
import java.util.function.Consumer;

import com.interviewcopilot.ai.adapter.model.AiChatRequest;
import com.interviewcopilot.ai.adapter.model.AiStreamEvent;
import com.interviewcopilot.ai.adapter.model.CancellationToken;
import com.interviewcopilot.ai.adapter.model.ProbeResult;
import com.interviewcopilot.ai.adapter.model.ProviderRuntimeConfig;
import com.interviewcopilot.ai.adapter.model.RemoteModel;

/**
 * AI 协议适配器 SPI（基线 §8，方法签名逐字一致）。
 *
 * <p>实现约定：
 * <ul>
 *   <li>阻塞式：{@link #streamChat} 在调用线程内消费上游流，通过 {@code sink} 回调事件；</li>
 *   <li>取消：每次读取前后检查 {@link CancellationToken}，并注册关闭底层连接的回调；</li>
 *   <li>异常：所有失败必须转换为 {@code AiProviderException}（稳定错误码 + 可重试标记）；</li>
 *   <li>密钥：不得写入日志或异常信息。</li>
 * </ul>
 */
public interface AiProtocolAdapter {

    /** 本适配器支持的协议。 */
    ProviderProtocol protocol();

    /**
     * 流式对话。
     *
     * @param cfg  运行时配置（含明文 Key）
     * @param req  统一请求
     * @param sink 事件回调（在调用线程内被调用）
     * @param ct   取消令牌
     */
    void streamChat(
            ProviderRuntimeConfig cfg,
            AiChatRequest req,
            Consumer<AiStreamEvent> sink,
            CancellationToken ct);

    /** 连通性探测（不产生对话费用优先走模型列表）。 */
    ProbeResult testConnection(ProviderRuntimeConfig cfg);

    /** 拉取远端模型列表。 */
    List<RemoteModel> listModels(ProviderRuntimeConfig cfg);
}
