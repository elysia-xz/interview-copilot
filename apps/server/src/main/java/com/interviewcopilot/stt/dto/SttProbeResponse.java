package com.interviewcopilot.stt.dto;

/**
 * STT 供应商连通性测试结果（TASK-084）。
 *
 * @param ok        是否通过
 * @param latencyMs 请求耗时（毫秒）
 * @param note      说明（明确写出：本次仅验证连通性/鉴权，未上传音频、未产生转写费用）
 */
public record SttProbeResponse(boolean ok, long latencyMs, String note) {
}
