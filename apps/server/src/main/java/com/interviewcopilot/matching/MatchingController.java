package com.interviewcopilot.matching;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.interviewcopilot.common.api.ApiResponse;
import com.interviewcopilot.common.error.BusinessException;
import com.interviewcopilot.common.error.ErrorCode;

/**
 * 匹配分析端点（TASK-073 / TASK-074）。
 *
 * <p>`POST /matching/analyze` 重新计算并持久化五状态矩阵；`GET /matching` 读取最近一次
 * 已保存结果（没有结果时返回 `MATCH_NOT_READY`）。所有端点要求 `X-ICP-Token`。
 */
@RestController
@RequestMapping("/matching")
public class MatchingController {

    private final MatchingService service;

    public MatchingController(MatchingService service) {
        this.service = service;
    }

    @PostMapping("/analyze")
    public ApiResponse<MatchingService.MatchAnalysis> analyze(
            @RequestBody(required = false) MatchRequest request) {
        if (request == null) {
            throw invalidIds();
        }
        long resumeId = requirePositive(request.resumeId());
        long jobId = requirePositive(request.jobId());
        return ApiResponse.ok(service.analyze(resumeId, jobId));
    }

    @GetMapping
    public ApiResponse<MatchingService.MatchAnalysis> latest(
            @RequestParam(name = "resumeId", required = false) Long resumeId,
            @RequestParam(name = "jobId", required = false) Long jobId) {
        return ApiResponse.ok(service.latest(requirePositive(resumeId), requirePositive(jobId)));
    }

    private static long requirePositive(Long value) {
        if (value == null || value <= 0) {
            throw invalidIds();
        }
        return value;
    }

    private static BusinessException invalidIds() {
        return new BusinessException(ErrorCode.COMMON_VALIDATION_FAILED,
                "resumeId 与 jobId 必须为正整数");
    }

    /** 匹配请求：`{resumeId, jobId}`。 */
    public record MatchRequest(Long resumeId, Long jobId) {
    }
}
