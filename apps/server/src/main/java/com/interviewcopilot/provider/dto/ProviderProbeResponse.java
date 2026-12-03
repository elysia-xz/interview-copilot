package com.interviewcopilot.provider.dto;

import java.util.List;

/**
 * 连通性测试响应（API.md §5.3.6）。
 *
 * @param ok        探测结论（`true` 表示网络可达且鉴权通过）
 * @param latencyMs 探测耗时（毫秒）
 * @param models    可选：远端模型 key 列表；未走模型列表时为 {@code null}（响应中省略）
 */
public record ProviderProbeResponse(boolean ok, long latencyMs, List<String> models) {

    public static ProviderProbeResponse ok(long latencyMs) {
        return new ProviderProbeResponse(true, latencyMs, null);
    }

    public static ProviderProbeResponse ok(long latencyMs, List<String> models) {
        return new ProviderProbeResponse(true, latencyMs, models);
    }
}
