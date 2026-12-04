package com.interviewcopilot.document;

import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.Charset;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.encryption.InvalidPasswordException;
import org.apache.pdfbox.text.PDFTextStripper;
import org.apache.poi.xwpf.extractor.XWPFWordExtractor;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.springframework.stereotype.Component;

import com.interviewcopilot.common.error.BusinessException;
import com.interviewcopilot.common.error.ErrorCode;

/**
 * 文档正文抽取（TASK-066 / ADR-023 §3）。
 *
 * <p>约束：
 * <ul>
 *   <li>只做**文本抽取**，不还原版式/表格结构，不做 OCR；</li>
 *   <li>加密 PDF、伪 DOCX、空文本都要给出**可区分的**失败原因；</li>
 *   <li>不落盘中间文件，全部内存流处理（隐私，ADR-023 §5）。</li>
 * </ul>
 */
@Component
public class DocumentTextExtractor {

    /** 单文档正文上限（字符）：超出截断（S6）。 */
    public static final int MAX_TEXT_CHARS = 200_000;

    /** 抽取结果：正文 + 是否被截断 + 页数（PDF）。 */
    public record ExtractedText(String text, boolean truncated, int pages) {
    }

    /**
     * 抽取正文。
     *
     * @param type    已通过扩展名与魔数校验的类型
     * @param content 原始字节
     */
    public ExtractedText extract(DocumentType type, byte[] content) {
        ExtractedText raw = switch (type) {
            case PDF -> extractPdf(content);
            case DOCX -> extractDocx(content);
            case TXT -> new ExtractedText(decodeText(content), false, 0);
        };
        String normalized = normalize(raw.text());
        if (normalized.isBlank()) {
            throw new BusinessException(ErrorCode.PROFILE_PARSE_FAILED,
                    "未能从文档中提取到文本：若为扫描件请改为粘贴文本");
        }
        boolean truncated = raw.truncated() || normalized.length() > MAX_TEXT_CHARS;
        String text = truncated ? normalized.substring(0, MAX_TEXT_CHARS) : normalized;
        return new ExtractedText(text, truncated, raw.pages());
    }

    private ExtractedText extractPdf(byte[] content) {
        try (PDDocument document = Loader.loadPDF(content)) {
            String text = new PDFTextStripper().getText(document);
            return new ExtractedText(text == null ? "" : text, false, document.getNumberOfPages());
        } catch (InvalidPasswordException encrypted) {
            // 不尝试破解，直接告知用户
            throw new BusinessException(ErrorCode.PROFILE_PARSE_FAILED, "该 PDF 已加密，无法解析，请改为粘贴文本");
        } catch (IOException | RuntimeException error) {
            throw parseFailed("PDF");
        }
    }

    private ExtractedText extractDocx(byte[] content) {
        try (XWPFDocument document = new XWPFDocument(new java.io.ByteArrayInputStream(content));
             XWPFWordExtractor extractor = new XWPFWordExtractor(document)) {
            String text = extractor.getText();
            return new ExtractedText(text == null ? "" : text, false, 0);
        } catch (IOException | RuntimeException error) {
            // 伪 DOCX（zip 但不是 docx）会在此抛出
            throw parseFailed("DOCX");
        }
    }

    /**
     * 文本解码：优先 UTF-8（严格模式），失败回退 GBK。
     *
     * <p>用严格解码而不是替换字符，才能区分"真的是文本"与"二进制文件被误当文本"。
     */
    private String decodeText(byte[] content) {
        String utf8 = strictDecode(content, StandardCharsets.UTF_8);
        if (utf8 != null) {
            return stripBom(utf8);
        }
        String gbk = strictDecode(content, Charset.forName("GBK"));
        if (gbk != null) {
            return stripBom(gbk);
        }
        throw new BusinessException(ErrorCode.DOC_UNSUPPORTED_TYPE,
                "无法识别文件编码，请另存为 UTF-8 文本后重试");
    }

    private static String strictDecode(byte[] content, Charset charset) {
        try {
            return charset.newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(ByteBuffer.wrap(content))
                    .toString();
        } catch (CharacterCodingException error) {
            return null;
        }
    }

    private static String stripBom(String text) {
        return text.startsWith("\uFEFF") ? text.substring(1) : text;
    }

    /** 统一换行、压缩连续空行，便于后续 LLM 解析与检索。 */
    private static String normalize(String text) {
        return text.replace("\r\n", "\n")
                .replace('\r', '\n')
                .replaceAll("[ \t]+\n", "\n")
                .replaceAll("\n{3,}", "\n\n")
                .trim();
    }

    private static BusinessException parseFailed(String kind) {
        return new BusinessException(ErrorCode.PROFILE_PARSE_FAILED,
                kind + " 解析失败：文件可能已损坏或格式不符，请检查后重试或改为粘贴文本");
    }

    /** 供导入服务预读文件头用（避免整块读两次）。 */
    public static byte[] readAll(InputStream input) throws IOException {
        return input.readAllBytes();
    }
}
