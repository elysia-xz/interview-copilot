package com.interviewcopilot.provider.dto;

import java.util.List;

/**
 * 同步结果（API.md §5.3.7）：{@code imported} 新增数、{@code updated} 更新数、{@code items} 本次涉及的模型。
 */
public record ModelSyncResult(int imported, int updated, List<ModelResponse> items) {
}
