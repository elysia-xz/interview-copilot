package com.interviewcopilot.profile;

import java.util.ArrayList;
import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import com.interviewcopilot.common.error.BusinessException;
import com.interviewcopilot.common.error.ErrorCode;
import com.interviewcopilot.document.DocumentTextExtractor;
import com.interviewcopilot.document.DocumentType;
import com.interviewcopilot.document.UploadGuard;
import com.interviewcopilot.profile.entity.ResumeDocument;
import com.interviewcopilot.profile.repository.ResumeDocumentMapper;

/**
 * 简历文档导入与管理（TASK-066 / ADR-023）。
 *
 * <p>本类只负责"拿到可信的正文文本并落库"，**不做** AI 结构化（TASK-067）。
 * 文本导入与文件导入共用同一条落库路径，保证两种入口行为一致。
 */
@Service
public class ResumeDocumentService {

    /** 文本粘贴的长度上限（字符）。 */
    public static final int MAX_TEXT_CHARS = DocumentTextExtractor.MAX_TEXT_CHARS;

    private final ResumeDocumentMapper mapper;
    private final UploadGuard uploadGuard;
    private final DocumentTextExtractor extractor;

    public ResumeDocumentService(
            ResumeDocumentMapper mapper, UploadGuard uploadGuard, DocumentTextExtractor extractor) {
        this.mapper = mapper;
        this.uploadGuard = uploadGuard;
        this.extractor = extractor;
    }

    /** 文本粘贴导入（S6：超长截断并提示）。 */
    @Transactional
    public ResumeDocument importText(String title, String content) {
        String text = content == null ? "" : content.trim();
        if (text.isEmpty()) {
            throw new BusinessException(ErrorCode.COMMON_VALIDATION_FAILED, "简历内容不能为空");
        }
        boolean truncated = text.length() > MAX_TEXT_CHARS;
        String stored = truncated ? text.substring(0, MAX_TEXT_CHARS) : text;

        ResumeDocument document = new ResumeDocument();
        document.setTitle(normalizeTitle(title, "粘贴的简历"));
        document.setSourceType("TEXT");
        document.setContentText(stored);
        document.setFileSize((long) stored.length());
        document.setParseStatus(truncated ? "PARSED" : "PARSED");
        document.setParseError(truncated ? "内容超过 200000 字符，已截断保存" : null);
        document.setIsActive(mapper.countAll() == 0);
        mapper.insert(document);
        if (Boolean.TRUE.equals(document.getIsActive())) {
            mapper.deactivateOthers(document.getId());
        }
        return document;
    }

    /**
     * 文件导入（PDF / DOCX / TXT）。
     *
     * <p>校验顺序：大小（S4）→ 扩展名+魔数（S3）→ 抽取（S7）→ 落库。
     * 任何失败都抛业务异常，不返回堆栈、不回显文件内容。
     */
    @Transactional
    public ResumeDocument importFile(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new BusinessException(ErrorCode.COMMON_VALIDATION_FAILED, "请选择要上传的文件");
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

        ResumeDocument document = new ResumeDocument();
        document.setTitle(normalizeTitle(stripExtension(originalName), originalName));
        document.setSourceType(type.name());
        document.setFileName(originalName);
        document.setFileSize((long) content.length);
        document.setContentText(extracted.text());
        document.setParseStatus("PARSED");
        document.setParseError(extracted.truncated() ? "正文超过 200000 字符，已截断保存" : null);
        document.setIsActive(mapper.countAll() == 0);
        mapper.insert(document);
        if (Boolean.TRUE.equals(document.getIsActive())) {
            mapper.deactivateOthers(document.getId());
        }
        return document;
    }

    /** 列表（不含正文）。 */
    public List<ResumeDocument> list() {
        return new ArrayList<>(mapper.listSummary());
    }

    /** 详情；不存在抛 {@code PROFILE_RESUME_NOT_FOUND}。 */
    public ResumeDocument require(long id) {
        ResumeDocument document = mapper.findById(id);
        if (document == null) {
            throw new BusinessException(ErrorCode.PROFILE_RESUME_NOT_FOUND, "简历不存在或已被删除");
        }
        return document;
    }

    @Transactional
    public ResumeDocument updateMeta(long id, String title, Boolean active) {
        require(id);
        String newTitle = title == null || title.isBlank() ? null : title.trim();
        mapper.updateMeta(id, newTitle == null ? null : truncate(newTitle, 120), active);
        if (Boolean.TRUE.equals(active)) {
            mapper.deactivateOthers(id);
        }
        return require(id);
    }

    @Transactional
    public void delete(long id) {
        require(id);
        mapper.deleteById(id);
    }

    private static String normalizeTitle(String title, String fallback) {
        String candidate = title == null ? "" : title.trim();
        if (candidate.isEmpty()) {
            candidate = fallback;
        }
        return truncate(candidate, 120);
    }

    private static String truncate(String value, int max) {
        return value.length() <= max ? value : value.substring(0, max);
    }

    private static String stripExtension(String fileName) {
        int dot = fileName.lastIndexOf('.');
        return dot > 0 ? fileName.substring(0, dot) : fileName;
    }
}
