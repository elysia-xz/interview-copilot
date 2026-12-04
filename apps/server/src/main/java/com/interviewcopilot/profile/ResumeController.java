package com.interviewcopilot.profile;

import java.util.List;
import java.util.Map;

import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import com.interviewcopilot.common.api.ApiResponse;
import com.interviewcopilot.profile.entity.ResumeDocument;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;

/**
 * 简历文档端点（TASK-066；API.md 将在 TASK-088 汇总回填）。
 *
 * <p>路径 {@code /profile/resumes}，`/api/v1` 由 context-path 提供。
 * 所有端点（除 `/health`）都要求 `X-ICP-Token`，由 `LocalTokenFilter` 统一拦截。
 */
@RestController
@RequestMapping("/profile/resumes")
public class ResumeController {

    private final ResumeDocumentService service;
    private final ResumeParseService parseService;
    private final ProfileFactService factService;

    public ResumeController(
            ResumeDocumentService service, ResumeParseService parseService, ProfileFactService factService) {
        this.service = service;
        this.parseService = parseService;
        this.factService = factService;
    }

    // ---- 事实（TASK-068）----

    /** 列出该简历的事实（含原文来源片段），可按 confirmStatus 过滤。 */
    @GetMapping("/{id}/facts")
    public ApiResponse<Map<String, List<ProfileFactMapper.FactRow>>> facts(
            @PathVariable("id") long id,
            @RequestParam(name = "confirmStatus", required = false) String confirmStatus) {
        return ApiResponse.ok(Map.of("items", factService.list(id, confirmStatus)));
    }

    /** 确认 / 拒绝一条事实。 */
    @PatchMapping("/facts/{factId}/confirm")
    public ApiResponse<ProfileFactMapper.FactRow> confirmFact(
            @PathVariable("factId") long factId, @RequestBody FactConfirmRequest request) {
        return ApiResponse.ok(factService.setStatus(factId, request.status()));
    }

    /** 修正事实内容（旧条目置 DELETED，新条目为 USER_CONFIRMED）。 */
    @PatchMapping("/facts/{factId}")
    public ApiResponse<ProfileFactMapper.FactRow> updateFact(
            @PathVariable("factId") long factId, @RequestBody FactUpdateRequest request) {
        return ApiResponse.ok(factService.updateContent(factId, request.content(), request.category()));
    }

    @DeleteMapping("/facts/{factId}")
    public ApiResponse<Map<String, Object>> deleteFact(@PathVariable("factId") long factId) {
        factService.delete(factId);
        return ApiResponse.ok(Map.of("id", factId, "deleted", true));
    }

    /** 事实的完整来源链（审计用）。 */
    @GetMapping("/facts/{factId}/sources")
    public ApiResponse<Map<String, List<String>>> factSources(@PathVariable("factId") long factId) {
        return ApiResponse.ok(Map.of("items", factService.sources(factId)));
    }

    /** 确认请求。 */
    public record FactConfirmRequest(String status) {
    }

    /** 修正请求。 */
    public record FactUpdateRequest(String content, String category) {
    }

    /**
     * 触发结构化解析（TASK-067）。
     *
     * <p>同步返回摘要；失败时抛业务异常并回滚，不写入半成品。
     * 抽取结果一律 `RESUME_EXTRACTED + PENDING`，需用户确认后才可作为已确认事实。
     */
    @PostMapping("/{id}/parse")
    public ApiResponse<ResumeParseService.ParseSummary> parse(@PathVariable("id") long id) {
        return ApiResponse.ok(parseService.parse(id));
    }

    /** 文本粘贴导入。 */
    @PostMapping
    public ApiResponse<ResumeResponse> create(@Valid @RequestBody ResumeCreateRequest request) {
        return ApiResponse.ok(ResumeResponse.of(service.importText(request.title(), request.content()), false));
    }

    /**
     * 文件导入（D3：渲染层 `input type=file` + FormData，**不新增 IPC 通道**）。
     *
     * <p>multipart 请求同样需要令牌；体积上限由 `spring.servlet.multipart`（S4 第一层）
     * 与 {@code UploadGuard}（第二层）双重保证。
     */
    @PostMapping(value = "/import", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ApiResponse<ResumeResponse> importFile(@RequestParam("file") MultipartFile file) {
        return ApiResponse.ok(ResumeResponse.of(service.importFile(file), false));
    }

    @GetMapping
    public ApiResponse<Map<String, List<ResumeResponse>>> list() {
        List<ResumeResponse> items = service.list().stream().map(doc -> ResumeResponse.of(doc, false)).toList();
        return ApiResponse.ok(Map.of("items", items));
    }

    @GetMapping("/{id}")
    public ApiResponse<ResumeResponse> get(@PathVariable("id") long id) {
        return ApiResponse.ok(ResumeResponse.of(service.require(id), true));
    }

    @PatchMapping("/{id}")
    public ApiResponse<ResumeResponse> patch(
            @PathVariable("id") long id, @RequestBody(required = false) ResumePatchRequest request) {
        String title = request == null ? null : request.title();
        Boolean active = request == null ? null : request.active();
        return ApiResponse.ok(ResumeResponse.of(service.updateMeta(id, title, active), false));
    }

    @DeleteMapping("/{id}")
    public ApiResponse<Map<String, Object>> delete(@PathVariable("id") long id) {
        service.delete(id);
        return ApiResponse.ok(Map.of("id", id, "deleted", true));
    }

    /** 文本导入请求体。 */
    public record ResumeCreateRequest(@NotBlank(message = "标题不能为空") String title, String content) {
    }

    /** 元信息修改。 */
    public record ResumePatchRequest(String title, Boolean active) {
    }

    /**
     * 响应体：`content` 仅在详情接口返回（列表不带正文，避免大字段传输）。
     */
    public record ResumeResponse(
            long id,
            String title,
            String sourceType,
            String fileName,
            Long fileSize,
            String parseStatus,
            String parseError,
            boolean active,
            String createdAt,
            String updatedAt,
            String content) {

        static ResumeResponse of(ResumeDocument doc, boolean includeContent) {
            return new ResumeResponse(
                    doc.getId() == null ? 0L : doc.getId(),
                    doc.getTitle(),
                    doc.getSourceType(),
                    doc.getFileName(),
                    doc.getFileSize(),
                    doc.getParseStatus(),
                    doc.getParseError(),
                    Boolean.TRUE.equals(doc.getIsActive()),
                    doc.getCreatedAt(),
                    doc.getUpdatedAt(),
                    includeContent ? doc.getContentText() : null);
        }
    }
}
