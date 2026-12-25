package com.interviewcopilot.job;

import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import com.interviewcopilot.common.error.BusinessException;
import com.interviewcopilot.common.error.ErrorCode;
import com.interviewcopilot.document.DocumentTextExtractor;
import com.interviewcopilot.document.DocumentType;
import com.interviewcopilot.document.UploadGuard;

/**
 * JD 文件导入（TASK-072）。
 *
 * <p>与简历导入共用同一套安全前置校验（TASK-066 / ADR-023）：
 * 大小（≤5 MB）→ 扩展名 + 魔数 → 纯文本抽取；**不落盘中间文件、不做 OCR**。
 * 抽取后按 {@link JobImportService#MAX_RAW_TEXT} 截断，再走同一条岗位创建路径。
 * 本服务只写 `job_profile`，不触碰任何个人资料表。
 */
@Service
public class JobImportService {

    /** 与 {@link JobService} 的 rawText 上限保持一致。 */
    static final int MAX_RAW_TEXT = 100_000;

    private final JobService jobService;
    private final UploadGuard uploadGuard;
    private final DocumentTextExtractor extractor;

    public JobImportService(JobService jobService, UploadGuard uploadGuard, DocumentTextExtractor extractor) {
        this.jobService = jobService;
        this.uploadGuard = uploadGuard;
        this.extractor = extractor;
    }

    /**
     * 导入 JD 文件（PDF / DOCX / TXT）并创建岗位档案。
     *
     * <p>失败时抛业务异常，由统一错误处理器映射为可读错误；不回显文件内容。
     */
    public JobService.JobDetail importFile(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new BusinessException(ErrorCode.COMMON_VALIDATION_FAILED, "请选择要上传的 JD 文件");
        }
        uploadGuard.assertSize(file.getSize());

        byte[] content;
        try {
            content = file.getBytes();
        } catch (java.io.IOException error) {
            throw new BusinessException(ErrorCode.PROFILE_PARSE_FAILED, "文件读取失败，请重试");
        }
        uploadGuard.assertSize(content.length);

        String originalName = uploadGuard.sanitizeFileName(file.getOriginalFilename());
        DocumentType type = uploadGuard.resolveType(file.getOriginalFilename(), content);
        DocumentTextExtractor.ExtractedText extracted = extractor.extract(type, content);

        String title = stripExtension(originalName);
        if (title == null || title.isBlank()) {
            title = "导入的岗位";
        }
        String rawText = extracted.text().length() > MAX_RAW_TEXT
                ? extracted.text().substring(0, MAX_RAW_TEXT)
                : extracted.text();

        return jobService.create(new JobService.JobCommand(
                title, null, rawText, null, null, null, null));
    }

    private static String stripExtension(String fileName) {
        int dot = fileName.lastIndexOf('.');
        return dot > 0 ? fileName.substring(0, dot) : fileName;
    }
}
