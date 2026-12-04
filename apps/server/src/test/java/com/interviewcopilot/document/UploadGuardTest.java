package com.interviewcopilot.document;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.charset.StandardCharsets;

import org.junit.jupiter.api.Test;

import com.interviewcopilot.common.error.BusinessException;
import com.interviewcopilot.common.error.ErrorCode;

/**
 * UT-DOC-002：上传前置校验（TASK-066 / ADR-023 §4.1 S3–S5）。
 */
class UploadGuardTest {

    private final UploadGuard guard = new UploadGuard();

    @Test
    void rejectsEmptyAndOversizeFiles() {
        assertThatThrownBy(() -> guard.assertSize(0))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).code())
                .isEqualTo(ErrorCode.DOC_UNSUPPORTED_TYPE);

        assertThatThrownBy(() -> guard.assertSize(UploadGuard.MAX_FILE_BYTES + 1))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).code())
                .isEqualTo(ErrorCode.DOC_TOO_LARGE);
    }

    @Test
    void acceptsExactlyAtLimit() {
        guard.assertSize(UploadGuard.MAX_FILE_BYTES); // 不应抛错
    }

    @Test
    void rejectsExtensionMismatchingMagicBytes() {
        // 文件名说 PDF，内容是纯文本 → 拒绝（防止伪装文件）
        byte[] text = "hello".getBytes(StandardCharsets.UTF_8);

        assertThatThrownBy(() -> guard.resolveType("resume.pdf", text))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).code())
                .isEqualTo(ErrorCode.DOC_UNSUPPORTED_TYPE);
    }

    @Test
    void acceptsMatchingMagicBytes() {
        byte[] pdf = "%PDF-1.7".getBytes(StandardCharsets.UTF_8);
        assertThat(guard.resolveType("resume.pdf", pdf)).isEqualTo(DocumentType.PDF);
    }

    @Test
    void sanitizesFileNameAgainstTraversalAndControlChars() {
        assertThat(guard.sanitizeFileName("C:\\Users\\me\\简历.pdf")).isEqualTo("简历.pdf");
        assertThat(guard.sanitizeFileName("../../etc/passwd.txt")).isEqualTo("passwd.txt");
        assertThat(guard.sanitizeFileName("bad\u0000name\u0007.txt")).isEqualTo("badname.txt");
        assertThat(guard.sanitizeFileName("   ")).isEqualTo("未命名文档");
        assertThat(guard.sanitizeFileName(null)).isEqualTo("未命名文档");
    }

    @Test
    void truncatesOverlongFileNameKeepingExtension() {
        String longName = "a".repeat(200) + ".pdf";
        String sanitized = guard.sanitizeFileName(longName);

        assertThat(sanitized).hasSizeLessThanOrEqualTo(UploadGuard.MAX_FILE_NAME_LENGTH);
        assertThat(sanitized).endsWith(".pdf");
    }
}
