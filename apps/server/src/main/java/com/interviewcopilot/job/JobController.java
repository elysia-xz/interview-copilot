package com.interviewcopilot.job;

import java.util.List;
import java.util.Map;

import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.interviewcopilot.common.api.ApiResponse;

/**
 * 岗位 JD 管理端点（TASK-070）。
 *
 * <p>路径 {@code /jobs}，`/api/v1` 由 context-path 提供；全部端点要求 `X-ICP-Token`。
 * **本任务不含 JD 解析**（`parse_status` 保持 `PENDING`，解析属 TASK-071）。
 */
@RestController
@RequestMapping("/jobs")
public class JobController {

    private final JobService service;

    public JobController(JobService service) {
        this.service = service;
    }

    @GetMapping
    public ApiResponse<Map<String, List<JobMapper.JobRow>>> list() {
        return ApiResponse.ok(Map.of("items", service.list()));
    }

    @GetMapping("/{id}")
    public ApiResponse<JobService.JobDetail> get(@PathVariable("id") long id) {
        return ApiResponse.ok(service.get(id));
    }

    @PostMapping
    public ApiResponse<JobService.JobDetail> create(@RequestBody JobRequest request) {
        return ApiResponse.ok(service.create(request.toCommand()));
    }

    @PutMapping("/{id}")
    public ApiResponse<JobService.JobDetail> update(
            @PathVariable("id") long id, @RequestBody JobRequest request) {
        return ApiResponse.ok(service.update(id, request.toCommand()));
    }

    @DeleteMapping("/{id}")
    public ApiResponse<Map<String, Object>> delete(@PathVariable("id") long id) {
        service.delete(id);
        return ApiResponse.ok(Map.of("id", id, "deleted", true));
    }

    /** 设为当前目标岗位（同一时刻只有一个）。 */
    @PostMapping("/{id}/activate")
    public ApiResponse<JobService.JobDetail> activate(@PathVariable("id") long id) {
        return ApiResponse.ok(service.activate(id));
    }

    // ---- 岗位要求 ----

    @GetMapping("/{id}/requirements")
    public ApiResponse<Map<String, List<JobMapper.RequirementRow>>> requirements(@PathVariable("id") long id) {
        return ApiResponse.ok(Map.of("items", service.get(id).requirements()));
    }

    @PostMapping("/{id}/requirements")
    public ApiResponse<JobMapper.RequirementRow> addRequirement(
            @PathVariable("id") long id, @RequestBody RequirementRequest request) {
        return ApiResponse.ok(service.addRequirement(id, request.toCommand()));
    }

    @PutMapping("/requirements/{requirementId}")
    public ApiResponse<JobMapper.RequirementRow> updateRequirement(
            @PathVariable("requirementId") long requirementId, @RequestBody RequirementRequest request) {
        return ApiResponse.ok(service.updateRequirement(requirementId, request.toCommand()));
    }

    @PatchMapping("/requirements/{requirementId}/confirm")
    public ApiResponse<JobMapper.RequirementRow> confirmRequirement(
            @PathVariable("requirementId") long requirementId, @RequestBody ConfirmRequest request) {
        return ApiResponse.ok(service.setRequirementStatus(requirementId, request.status()));
    }

    @DeleteMapping("/requirements/{requirementId}")
    public ApiResponse<Map<String, Object>> deleteRequirement(@PathVariable("requirementId") long requirementId) {
        service.deleteRequirement(requirementId);
        return ApiResponse.ok(Map.of("id", requirementId, "deleted", true));
    }

    /** 岗位入参。 */
    public record JobRequest(
            String title,
            String company,
            String rawText,
            String seniority,
            Double yearsRequired,
            String domain,
            List<RequirementRequest> requirements) {

        JobService.JobCommand toCommand() {
            List<JobService.RequirementCommand> items = requirements == null
                    ? null
                    : requirements.stream().map(RequirementRequest::toCommand).toList();
            return new JobService.JobCommand(title, company, rawText, seniority, yearsRequired, domain, items);
        }
    }

    /** 要求入参。 */
    public record RequirementRequest(String category, String skill, String level, String evidenceHint) {

        JobService.RequirementCommand toCommand() {
            return new JobService.RequirementCommand(category, skill, level, evidenceHint);
        }
    }

    /** 确认入参。 */
    public record ConfirmRequest(String status) {
    }
}
