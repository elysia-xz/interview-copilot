package com.interviewcopilot.provider;

import java.util.List;
import java.util.Map;

import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.interviewcopilot.common.api.ApiResponse;
import com.interviewcopilot.provider.dto.AggregatedModelResponse;
import com.interviewcopilot.provider.dto.ModelCreateRequest;
import com.interviewcopilot.provider.dto.ModelResponse;
import com.interviewcopilot.provider.dto.ModelSyncResult;
import com.interviewcopilot.provider.dto.ModelUpdateRequest;

import jakarta.validation.Valid;

/**
 * 模型相关端点（API.md §5.3.7–5.3.9、§5.4）。
 *
 * <p>包含两组路径：
 * <ul>
 *   <li>{@code /providers/{id}/models}（新增、列表、同步）；</li>
 *   <li>{@code /models/{id}}（更新、删除）与 {@code /models}（聚合列表）。</li>
 * </ul>
 */
@RestController
public class ModelController {

    private final ModelService modelService;

    public ModelController(ModelService modelService) {
        this.modelService = modelService;
    }

    /** 5.3.8：某供应商下的全部模型。 */
    @GetMapping("/providers/{id}/models")
    public ApiResponse<Map<String, List<ModelResponse>>> listByProvider(@PathVariable("id") long id) {
        return ApiResponse.ok(Map.of("items", modelService.listByProvider(id)));
    }

    /** 5.3.9：手工新增模型。 */
    @PostMapping("/providers/{id}/models")
    public ApiResponse<ModelResponse> create(
            @PathVariable("id") long id, @Valid @RequestBody ModelCreateRequest request) {
        return ApiResponse.ok(modelService.create(id, request));
    }

    /** 5.3.7：同步远端模型。 */
    @PostMapping("/providers/{id}/models/sync")
    public ApiResponse<ModelSyncResult> sync(@PathVariable("id") long id) {
        return ApiResponse.ok(modelService.sync(id));
    }

    /** 5.4.1：更新模型。 */
    @PutMapping("/models/{id}")
    public ApiResponse<ModelResponse> update(
            @PathVariable("id") long id, @Valid @RequestBody ModelUpdateRequest request) {
        return ApiResponse.ok(modelService.update(id, request));
    }

    /** 5.4.2：删除模型。 */
    @DeleteMapping("/models/{id}")
    public ApiResponse<Map<String, Object>> delete(@PathVariable("id") long id) {
        modelService.delete(id);
        return ApiResponse.ok(Map.of("id", id, "deleted", true));
    }

    /** 5.4.3：聚合模型列表（问答页选择器）。 */
    @GetMapping("/models")
    public ApiResponse<Map<String, List<AggregatedModelResponse>>> listAggregated(
            @RequestParam(name = "enabledOnly", defaultValue = "false") boolean enabledOnly) {
        return ApiResponse.ok(Map.of("items", modelService.listAggregated(enabledOnly)));
    }
}
