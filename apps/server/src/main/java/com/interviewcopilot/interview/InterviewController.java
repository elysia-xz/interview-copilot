package com.interviewcopilot.interview;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.interviewcopilot.common.api.ApiResponse;
import com.interviewcopilot.interview.dto.InterviewAnswerRequest;
import com.interviewcopilot.interview.dto.InterviewAnswerResponse;
import com.interviewcopilot.interview.dto.InterviewEvaluationResponse;
import com.interviewcopilot.interview.dto.InterviewFinishResponse;
import com.interviewcopilot.interview.dto.InterviewNextResponse;
import com.interviewcopilot.interview.dto.InterviewSessionCreateRequest;
import com.interviewcopilot.interview.dto.InterviewSessionResponse;
import com.interviewcopilot.interview.dto.TrainingComparisonResponse;
import com.interviewcopilot.interview.dto.TrainingHistoryItem;
import com.interviewcopilot.interview.dto.TrainingReportResponse;

import java.util.List;
import java.util.Map;

import jakarta.validation.Valid;

/**
 * 面试会话端点（TASK-081 / TASK-082）。
 *
 * <p>创建/结束（TASK-081）+ AI 面试官下一题/追问与回答判定（TASK-082）；
 * `/report` 属于后续任务。
 */
@RestController
@RequestMapping("/interview")
public class InterviewController {

    private final InterviewSessionService service;
    private final InterviewDialogService dialogService;
    private final InterviewEvaluationService evaluationService;
    private final TrainingReportService reportService;
    private final TrainingHistoryService historyService;

    public InterviewController(
            InterviewSessionService service,
            InterviewDialogService dialogService,
            InterviewEvaluationService evaluationService,
            TrainingReportService reportService,
            TrainingHistoryService historyService) {
        this.service = service;
        this.dialogService = dialogService;
        this.evaluationService = evaluationService;
        this.reportService = reportService;
        this.historyService = historyService;
    }

    /** 历史训练记录（TASK-090）：按开始时间倒序；已删除记录不会出现。 */
    @GetMapping("/sessions")
    public ApiResponse<Map<String, List<TrainingHistoryItem>>> history() {
        return ApiResponse.ok(Map.of("items", historyService.list()));
    }

    /** 两次训练并列对比（TASK-090）：只展示两份报告，不计算进步曲线。 */
    @GetMapping("/sessions/compare")
    public ApiResponse<TrainingComparisonResponse> compare(
            @RequestParam(value = "left", required = false) Long left,
            @RequestParam(value = "right", required = false) Long right) {
        if (left == null || right == null) {
            throw new com.interviewcopilot.common.error.BusinessException(
                    com.interviewcopilot.common.error.ErrorCode.COMMON_VALIDATION_FAILED,
                    "left 与 right 必须提供且为正整数");
        }
        return ApiResponse.ok(historyService.compare(left, right));
    }

    /** 创建面试会话（绑定 chat_session 1:1，写入角色/留存/语音开关）。 */
    @PostMapping("/sessions")
    public ApiResponse<InterviewSessionResponse> create(
            @Valid @RequestBody(required = false) InterviewSessionCreateRequest request) {
        return ApiResponse.ok(service.create(request));
    }

    /** 会话详情（工作台恢复/状态查询）。 */
    @GetMapping("/sessions/{id}")
    public ApiResponse<InterviewSessionResponse> get(@PathVariable("id") long id) {
        return ApiResponse.ok(service.get(id));
    }

    /** 结束面试：SAVE 留存；DISCARD 物理删除会话与消息。 */
    @PostMapping("/sessions/{id}/finish")
    public ApiResponse<InterviewFinishResponse> finish(@PathVariable("id") long id) {
        return ApiResponse.ok(service.finish(id));
    }

    /** 训练报告（TASK-089）：基于已保存评价确定性生成；空场次有明确提示，不虚构盲区/建议。 */
    @GetMapping("/sessions/{id}/report")
    public ApiResponse<TrainingReportResponse> report(@PathVariable("id") long id) {
        return ApiResponse.ok(reportService.report(id));
    }

    /** 双角色证据化评价（TASK-088）：评价最近的“候选人式回答”，每个分数必须带原话引用。 */
    @PostMapping("/sessions/{id}/evaluations")
    public ApiResponse<InterviewEvaluationResponse> evaluate(@PathVariable("id") long id) {
        return ApiResponse.ok(evaluationService.evaluateLatest(id));
    }

    /** 生成下一题（含追问/纠偏判定；计划耗尽返回 FINISHED）。 */
    @PostMapping("/sessions/{id}/next")
    public ApiResponse<InterviewNextResponse> next(@PathVariable("id") long id) {
        return ApiResponse.ok(dialogService.next(id));
    }

    /** 提交候选人回答并返回四维判定。 */
    @PostMapping("/sessions/{id}/answers")
    public ApiResponse<InterviewAnswerResponse> submitAnswer(
            @PathVariable("id") long id,
            @Valid @RequestBody InterviewAnswerRequest request) {
        return ApiResponse.ok(dialogService.submitAnswer(id, request.answer()));
    }
}
