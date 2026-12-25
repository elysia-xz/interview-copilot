package com.interviewcopilot.stt;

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
import com.interviewcopilot.stt.dto.SttProbeResponse;
import com.interviewcopilot.stt.dto.SttProviderCreateRequest;
import com.interviewcopilot.stt.dto.SttProviderResponse;
import com.interviewcopilot.stt.dto.SttProviderUpdateRequest;

import jakarta.validation.Valid;

/**
 * STT 供应商端点（TASK-084 / ADR-025）。
 *
 * <p>`GET/POST /stt/providers`、`GET/PUT/DELETE /stt/providers/{id}`、`POST /stt/providers/{id}/test`。
 * 与 `/providers`（LLM 供应商）完全独立；所有端点需 {@code X-ICP-Token}。
 */
@RestController
@RequestMapping("/stt/providers")
public class SttProviderController {

    private final SttProviderService service;
    private final SttProviderProbeService probeService;

    public SttProviderController(SttProviderService service, SttProviderProbeService probeService) {
        this.service = service;
        this.probeService = probeService;
    }

    @GetMapping
    public ApiResponse<Map<String, List<SttProviderResponse>>> list() {
        return ApiResponse.ok(Map.of("items", service.list()));
    }

    @GetMapping("/{id}")
    public ApiResponse<SttProviderResponse> get(@PathVariable("id") long id) {
        return ApiResponse.ok(service.get(id));
    }

    @PostMapping
    public ApiResponse<SttProviderResponse> create(
            @Valid @RequestBody SttProviderCreateRequest request) {
        return ApiResponse.ok(service.create(request));
    }

    @PutMapping("/{id}")
    public ApiResponse<SttProviderResponse> update(
            @PathVariable("id") long id,
            @Valid @RequestBody SttProviderUpdateRequest request) {
        return ApiResponse.ok(service.update(id, request));
    }

    @DeleteMapping("/{id}")
    public ApiResponse<Map<String, Object>> delete(@PathVariable("id") long id) {
        service.delete(id);
        return ApiResponse.ok(Map.of("id", id, "deleted", true));
    }

    /** 连通性/鉴权测试：只探测 /models，不上传音频、不产生转写费用。 */
    @PostMapping("/{id}/test")
    public ApiResponse<SttProbeResponse> test(@PathVariable("id") long id) {
        return ApiResponse.ok(probeService.probe(id));
    }
}
