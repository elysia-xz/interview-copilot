package com.interviewcopilot.document;

import java.util.Locale;

import org.springframework.stereotype.Component;

import com.interviewcopilot.common.error.BusinessException;
import com.interviewcopilot.common.error.ErrorCode;

/**
 * 上传前置校验（TASK-066 / ADR-023 §4.1 S3–S5）。
 *
 * <p>职责集中在一处，避免"每个入口各写一遍校验"导致漏项。
 * 这里**不读全文**，只看文件名、长度与文件头。
 */
@Component
public class UploadGuard {

    /** 单文件上限 5 MB（S4）。 */
    public static final long MAX_FILE_BYTES = 5L * 1024 * 1024;

    /** 文件名展示长度上限（S5）。 */
    public static final int MAX_FILE_NAME_LENGTH = 120;

    /**
     * 校验大小。
     *
     * @throws BusinessException {@code DOC_TOO_LARGE}
     */
    public void assertSize(long bytes) {
        if (bytes <= 0) {
            throw new BusinessException(ErrorCode.DOC_UNSUPPORTED_TYPE, "文件为空，请检查后重试");
        }
        if (bytes > MAX_FILE_BYTES) {
            throw new BusinessException(ErrorCode.DOC_TOO_LARGE,
                    "文件超出大小限制（上限 5 MB），请压缩或粘贴关键内容");
        }
    }

    /**
     * 判定文档类型：扩展名（S3 第一道）+ 魔数（S3 第三道）。
     *
     * @param fileName 原始文件名（仅用于取扩展名，不落盘）
     * @param content  文件内容
     */
    public DocumentType resolveType(String fileName, byte[] content) {
        DocumentType byName = DocumentType.fromFileName(fileName);
        byte[] head = new byte[Math.min(4, content.length)];
        System.arraycopy(content, 0, head, 0, head.length);
        if (!byName.matchesMagic(head)) {
            // 扩展名与内容不符：可能是伪装文件，按不支持处理（不回显内容）
            throw new BusinessException(ErrorCode.DOC_UNSUPPORTED_TYPE,
                    "文件内容与扩展名不符，已拒绝导入");
        }
        return byName;
    }

    /**
     * 清洗展示用文件名（S5）：去掉路径分隔符与控制字符，截断长度。
     *
     * <p>**绝不**用原始文件名做路径拼接（本服务也不写临时文件）。
     */
    public String sanitizeFileName(String fileName) {
        if (fileName == null || fileName.isBlank()) {
            return "未命名文档";
        }
        String base = fileName.replace('\\', '/');
        int slash = base.lastIndexOf('/');
        if (slash >= 0) {
            base = base.substring(slash + 1);
        }
        String cleaned = base.replaceAll("[\\p{Cntrl}]", "").trim();
        if (cleaned.isEmpty()) {
            return "未命名文档";
        }
        if (cleaned.length() > MAX_FILE_NAME_LENGTH) {
            String ext = "";
            int dot = cleaned.lastIndexOf('.');
            if (dot > 0 && cleaned.length() - dot <= 8) {
                ext = cleaned.substring(dot).toLowerCase(Locale.ROOT);
            }
            cleaned = cleaned.substring(0, MAX_FILE_NAME_LENGTH - ext.length()) + ext;
        }
        return cleaned;
    }
}
