package com.interviewcopilot.prompt;

import java.util.List;
import java.util.Map;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.interviewcopilot.common.api.ApiResponse;
import com.interviewcopilot.prompt.dto.PromptTemplateResponse;

/**
 * 提示词模板端点（API.md §5.5）。
 *
 * <p>路径只写 {@code /prompts}；{@code /api/v1} 由 context-path 提供。
 * 需要 {@code X-ICP-Token}（由 TASK-008 过滤器统一校验）。
 */
@RestController
@RequestMapping("/prompts")
public class PromptController {

    private final PromptService promptService;

    public PromptController(PromptService promptService) {
        this.promptService = promptService;
    }

    @GetMapping
    public ApiResponse<Map<String, List<PromptTemplateResponse>>> list() {
        return ApiResponse.ok(Map.of("items", promptService.list()));
    }
}
