package com.interviewcopilot.document;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.ByteArrayOutputStream;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;

import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.apache.poi.xwpf.usermodel.XWPFParagraph;
import org.apache.poi.xwpf.usermodel.XWPFRun;
import org.junit.jupiter.api.Test;

import com.interviewcopilot.common.error.BusinessException;
import com.interviewcopilot.common.error.ErrorCode;

/**
 * UT-DOC-001：文档类型判定、魔数校验与文本抽取（TASK-066 / ADR-023 §3）。
 *
 * <p>测试固件全部**程序化生成**（PDFBox/POI 写出真实文件字节），不使用伪造字符串，
 * 这样抽取链路是真正跑通的。
 */
class DocumentTextExtractorTest {

    private final DocumentTextExtractor extractor = new DocumentTextExtractor();

    // ---- 固件 ----

    private static byte[] pdfWithText(String text) throws Exception {
        try (PDDocument document = new PDDocument()) {
            PDPage page = new PDPage();
            document.addPage(page);
            try (PDPageContentStream cs = new PDPageContentStream(document, page)) {
                cs.beginText();
                cs.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA), 12);
                cs.newLineAtOffset(72, 700);
                cs.showText(text);
                cs.endText();
            }
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            document.save(out);
            return out.toByteArray();
        }
    }

    private static byte[] docxWithText(String... paragraphs) throws Exception {
        try (XWPFDocument document = new XWPFDocument()) {
            for (String line : paragraphs) {
                XWPFParagraph paragraph = document.createParagraph();
                XWPFRun run = paragraph.createRun();
                run.setText(line);
            }
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            document.write(out);
            return out.toByteArray();
        }
    }

    // ---- 类型判定 ----

    @Test
    void detectsTypeByExtensionAndRejectsLegacyDoc() {
        assertThat(DocumentType.fromFileName("张三-简历.pdf")).isEqualTo(DocumentType.PDF);
        assertThat(DocumentType.fromFileName("RESUME.DOCX")).isEqualTo(DocumentType.DOCX);
        assertThat(DocumentType.fromFileName("note.txt")).isEqualTo(DocumentType.TXT);

        // .doc 旧格式明确不支持
        assertThatThrownBy(() -> DocumentType.fromFileName("old.doc"))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).code())
                .isEqualTo(ErrorCode.DOC_UNSUPPORTED_TYPE);
    }

    @Test
    void magicBytesRejectDisguisedFile() {
        byte[] zipHead = {0x50, 0x4B, 0x03, 0x04};
        byte[] pdfHead = {0x25, 0x50, 0x44, 0x46};

        assertThat(DocumentType.PDF.matchesMagic(pdfHead)).isTrue();
        assertThat(DocumentType.PDF.matchesMagic(zipHead)).isFalse();
        assertThat(DocumentType.DOCX.matchesMagic(zipHead)).isTrue();
        assertThat(DocumentType.DOCX.matchesMagic(pdfHead)).isFalse();
        // 文本无魔数约束，交由编码判定
        assertThat(DocumentType.TXT.matchesMagic(new byte[] {0x41, 0x42, 0x43, 0x44})).isTrue();
    }

    // ---- 抽取 ----

    @Test
    void extractsTextFromRealPdf() throws Exception {
        byte[] pdf = pdfWithText("Java Spring Boot Redis project experience");

        DocumentTextExtractor.ExtractedText result = extractor.extract(DocumentType.PDF, pdf);

        assertThat(result.text()).contains("Java").contains("Redis");
        assertThat(result.pages()).isEqualTo(1);
        assertThat(result.truncated()).isFalse();
    }

    @Test
    void extractsTextFromRealDocxIncludingMultipleParagraphs() throws Exception {
        byte[] docx = docxWithText("工作经历：某公司 Java 后端", "项目：订单系统，使用 Redis 缓存");

        DocumentTextExtractor.ExtractedText result = extractor.extract(DocumentType.DOCX, docx);

        assertThat(result.text()).contains("工作经历").contains("Redis 缓存");
    }

    @Test
    void decodesUtf8AndGbkTextAndStripsBom() {
        String chinese = "个人简历：五年 Java 经验";
        DocumentTextExtractor.ExtractedText utf8 =
                extractor.extract(DocumentType.TXT, ("\uFEFF" + chinese).getBytes(StandardCharsets.UTF_8));
        assertThat(utf8.text()).isEqualTo(chinese);

        DocumentTextExtractor.ExtractedText gbk =
                extractor.extract(DocumentType.TXT, chinese.getBytes(Charset.forName("GBK")));
        assertThat(gbk.text()).isEqualTo(chinese);
    }

    @Test
    void binaryContentAsTxtIsRejected() {
        // 非法 UTF-8 且非法 GBK 的字节序列
        byte[] binary = {(byte) 0xFF, (byte) 0xFE, (byte) 0x00, (byte) 0x81};

        assertThatThrownBy(() -> extractor.extract(DocumentType.TXT, binary))
                .isInstanceOf(BusinessException.class);
    }

    @Test
    void corruptedPdfGivesParseFailedNotStackTrace() {
        byte[] fakePdf = "%PDF-1.7\nthis is not a real pdf".getBytes(StandardCharsets.UTF_8);

        assertThatThrownBy(() -> extractor.extract(DocumentType.PDF, fakePdf))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getMessage())
                .asString()
                .doesNotContain("Exception")
                .contains("解析失败");
    }

    @Test
    void emptyTextGivesActionableMessage() throws Exception {
        // 空白 DOCX（无段落文本）
        byte[] docx = docxWithText("");

        assertThatThrownBy(() -> extractor.extract(DocumentType.DOCX, docx))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getMessage())
                .asString()
                .contains("扫描件");
    }

    @Test
    void longTextIsTruncatedToLimit() {
        String huge = "A".repeat(DocumentTextExtractor.MAX_TEXT_CHARS + 50);

        DocumentTextExtractor.ExtractedText result =
                extractor.extract(DocumentType.TXT, huge.getBytes(StandardCharsets.UTF_8));

        assertThat(result.truncated()).isTrue();
        assertThat(result.text()).hasSize(DocumentTextExtractor.MAX_TEXT_CHARS);
    }

    @Test
    void normalizesLineEndingsAndExcessBlankLines() {
        DocumentTextExtractor.ExtractedText result =
                extractor.extract(DocumentType.TXT, "行1\r\n行2\r\n\r\n\r\n行3   ".getBytes(StandardCharsets.UTF_8));

        assertThat(result.text()).isEqualTo("行1\n行2\n\n行3");
    }
}
