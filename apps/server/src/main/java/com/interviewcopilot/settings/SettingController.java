package com.interviewcopilot.settings;

import java.util.Map;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.interviewcopilot.common.api.ApiResponse;

/**
 * 设置端点（API.md §5.2）。
 *
 * <p>{@code data} 直接是 {@code {key:value}} 映射（不是 {@code {items:...}}），
 * 与 API.md 示例逐字一致。
 */
@RestController
@RequestMapping("/settings")
public class SettingController {

    private final SettingService settingService;

    public SettingController(SettingService settingService) {
        this.settingService = settingService;
    }

    /** 5.2.1：全量设置。 */
    @GetMapping
    public ApiResponse<Map<String, String>> get() {
        return ApiResponse.ok(settingService.getAll());
    }

    /** 5.2.2：部分更新，返回更新后的全量设置。 */
    @PutMapping
    public ApiResponse<Map<String, String>> update(@RequestBody(required = false) SettingUpdateRequest request) {
        Map<String, String> items = request == null ? null : request.items();
        return ApiResponse.ok(settingService.update(items));
    }

    /**
     * 请求体：{@code {"items": {"key": "value"}}}。
     *
     * <p>用 record 接收以便 {@code items} 缺失时得到 {@code null} 并统一走校验器报 400。
     */
    public record SettingUpdateRequest(Map<String, String> items) {
    }
}
