package com.interviewcopilot.provider;

import java.util.List;
import java.util.Map;

import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.interviewcopilot.common.api.ApiResponse;
import com.interviewcopilot.common.api.PageResult;
import com.interviewcopilot.provider.dto.ProviderCreateRequest;
import com.interviewcopilot.provider.dto.ProviderProbeResponse;
import com.interviewcopilot.provider.dto.ProviderResponse;
import com.interviewcopilot.provider.dto.ProviderUpdateRequest;

import jakarta.validation.Valid;

/**
 * 供应商 REST 端点（API.md §5.3.1–5.3.5）。
 *
 * <p>路径只写 {@code /providers}；{@code /api/v1} 由 {@code server.servlet.context-path} 提供。
 * 所有端点均需 {@code X-ICP-Token}（由 TASK-008 的过滤器统一校验）。
 */
@RestController
@RequestMapping("/providers")
public class ProviderController {

    private final ProviderService providerService;
    private final ProviderProbeService providerProbeService;

    public ProviderController(
            ProviderService providerService, ProviderProbeService providerProbeService) {
        this.providerService = providerService;
        this.providerProbeService = providerProbeService;
    }

    /** 列表：返回 {items} 结构（与 PageResult 形状一致，但本端点不分页）。 */
    @GetMapping
    public ApiResponse<Map<String, List<ProviderResponse>>> list() {
        return ApiResponse.ok(Map.of("items", providerService.list()));
    }

    @GetMapping("/{id}")
    public ApiResponse<ProviderResponse> get(@PathVariable("id") long id) {
        return ApiResponse.ok(providerService.get(id));
    }

    @PostMapping
    public ApiResponse<ProviderResponse> create(@Valid @RequestBody ProviderCreateRequest request) {
        return ApiResponse.ok(providerService.create(request));
    }

    @PutMapping("/{id}")
    public ApiResponse<ProviderResponse> update(
            @PathVariable("id") long id, @Valid @RequestBody ProviderUpdateRequest request) {
        return ApiResponse.ok(providerService.update(id, request));
    }

    /**
     * 5.3.6：连通性测试。优先走模型列表端点，不产生对话费用。
     */
    @PostMapping("/{id}/test")
    public ApiResponse<ProviderProbeResponse> test(@PathVariable("id") long id) {
        return ApiResponse.ok(providerProbeService.probe(id));
    }

    @DeleteMapping("/{id}")
    public ApiResponse<Map<String, Object>> delete(@PathVariable("id") long id) {
        providerService.delete(id);
        return ApiResponse.ok(Map.of("id", id, "deleted", true));
    }

    /** 供后续任务复用：分页形状（本任务列表不分页，保留以统一契约）。 */
    @SuppressWarnings("unused")
    private static PageResult<ProviderResponse> asPage(List<ProviderResponse> items) {
        return PageResult.of(items, items.size(), 1, items.size());
    }
}
