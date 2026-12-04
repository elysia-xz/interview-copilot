package com.interviewcopilot.document;

import java.util.Locale;

import com.interviewcopilot.common.error.BusinessException;
import com.interviewcopilot.common.error.ErrorCode;

/**
 * 支持的导入文档类型（TASK-066 / ADR-023 §3、S3）。
 *
 * <p>**三重校验**：扩展名 → Content-Type → 文件魔数。任一不符即拒绝，
 * 只凭扩展名判断会导致把任意文件当作文档解析（既浪费也可能触发解析器缺陷）。
 */
public enum DocumentType {

    PDF("pdf", "application/pdf"),
    DOCX("docx", "application/vnd.openxmlformats-officedocument.wordprocessingml.document"),
    TXT("txt", "text/plain");

    private final String extension;
    private final String contentType;

    DocumentType(String extension, String contentType) {
        this.extension = extension;
        this.contentType = contentType;
    }

    public String extension() {
        return extension;
    }

    public String contentType() {
        return contentType;
    }

    /** 按扩展名判定（第一道）。 */
    public static DocumentType fromFileName(String fileName) {
        String name = fileName == null ? "" : fileName.toLowerCase(Locale.ROOT);
        if (name.endsWith(".pdf")) {
            return PDF;
        }
        if (name.endsWith(".docx")) {
            return DOCX;
        }
        if (name.endsWith(".txt")) {
            return TXT;
        }
        // .doc（旧版二进制）明确不支持：避免被误认为 DOCX
        if (name.endsWith(".doc")) {
            throw unsupported();
        }
        throw unsupported();
    }

    /**
     * 按魔数校验（第三道，最可靠）。
     *
     * @param head 文件头若干字节
     * @return 与魔数匹配的类型；不匹配返回 {@code null}
     */
    public boolean matchesMagic(byte[] head) {
        if (head == null || head.length < 4) {
            return false;
        }
        return switch (this) {
            // %PDF-
            case PDF -> head[0] == 0x25 && head[1] == 0x50 && head[2] == 0x44 && head[3] == 0x46;
            // ZIP 容器（PK\x03\x04），DOCX 是 zip；内部结构由解析器进一步校验 word/document.xml
            case DOCX -> head[0] == 0x50 && head[1] == 0x4B && head[2] == 0x03 && head[3] == 0x04;
            // 文本无固定魔数：由 UTF-8/GBK 可解码性判定（见 TxtTextExtractor）
            case TXT -> true;
        };
    }

    public static BusinessException unsupported() {
        return new BusinessException(ErrorCode.DOC_UNSUPPORTED_TYPE, "不支持的文件类型，仅支持 PDF、DOCX、TXT");
    }
}
