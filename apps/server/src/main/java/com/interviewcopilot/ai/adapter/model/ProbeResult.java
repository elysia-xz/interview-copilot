package com.interviewcopilot.ai.adapter.model;

/**
 * 供应商连通性探测结果（API.md §5.3.6）。
 *
 * @param ok        是否连通且鉴权通过
 * @param latencyMs 探测耗时（毫秒）
 * @param modelKeys 可选：远端模型 key 列表（探测走模型列表接口时有值）
 */
public record ProbeResult(boolean ok, long latencyMs, java.util.List<String> modelKeys) {

    public ProbeResult {
        modelKeys = modelKeys == null ? java.util.List.of() : java.util.List.copyOf(modelKeys);
    }

    public static ProbeResult ok(long latencyMs) {
        return new ProbeResult(true, latencyMs, java.util.List.of());
    }

    public static ProbeResult ok(long latencyMs, java.util.List<String> modelKeys) {
        return new ProbeResult(true, latencyMs, modelKeys);
    }

    public static ProbeResult failed(long latencyMs) {
        return new ProbeResult(false, latencyMs, java.util.List.of());
    }
}
