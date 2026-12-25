package com.interviewcopilot.stt;

import java.io.IOException;
import java.util.Locale;
import java.util.Map;

import org.springframework.stereotype.Component;
import org.springframework.web.multipart.MultipartFile;

import com.interviewcopilot.common.error.BusinessException;
import com.interviewcopilot.common.error.ErrorCode;
import com.interviewcopilot.stt.adapter.SttAudio;

/**
 * 音频上传校验（TASK-085）：大小 ≤5 MB、MIME 在允许集合内、文件头（魔数）与格式匹配。
 *
 * <p>允许的格式（与 OpenAI Whisper 兼容）：webm/wav/ogg/mp3/m4a(mp4)。
 * 校验失败：超过 5 MB → 413 {@code DOC_TOO_LARGE}；不支持的格式 → 415
 * {@code DOC_UNSUPPORTED_TYPE}；空/损坏/头不匹配 → 422 {@code PROFILE_PARSE_FAILED}。
 *
 * <p>**只在内存中处理字节**：不写临时文件、不记录音频内容；校验失败的信息也不包含音频。
 */
@Component
public class SttAudioValidator {

    public static final long MAX_AUDIO_BYTES = 5L * 1024 * 1024;

    private static final Map<String, String> MIME_TO_KIND = Map.ofEntries(
            Map.entry("audio/webm", "webm"),
            Map.entry("video/webm", "webm"),
            Map.entry("audio/ogg", "ogg"),
            Map.entry("audio/wav", "wav"),
            Map.entry("audio/x-wav", "wav"),
            Map.entry("audio/wave", "wav"),
            Map.entry("audio/mpeg", "mp3"),
            Map.entry("audio/mp3", "mp3"),
            Map.entry("audio/mp4", "mp4"),
            Map.entry("audio/x-m4a", "m4a"),
            Map.entry("audio/m4a", "m4a"));

    private static final Map<String, String> EXT_TO_MIME = Map.ofEntries(
            Map.entry("webm", "audio/webm"),
            Map.entry("ogg", "audio/ogg"),
            Map.entry("wav", "audio/wav"),
            Map.entry("mp3", "audio/mpeg"),
            Map.entry("m4a", "audio/mp4"),
            Map.entry("mp4", "audio/mp4"));

    public SttAudio validate(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw validation("audio", "音频文件不能为空，请重新录制或改用文字输入");
        }
        if (file.getSize() > MAX_AUDIO_BYTES) {
            throw new BusinessException(ErrorCode.DOC_TOO_LARGE,
                    "音频文件不能超过 5 MB，请缩短录音或改用文字输入");
        }
        String mime = normalizeMime(file.getContentType());
        String ext = extensionOf(file.getOriginalFilename());
        if (mime.isEmpty() && ext != null) {
            mime = EXT_TO_MIME.getOrDefault(ext, "");
        }
        String kind = MIME_TO_KIND.get(mime);
        if (kind == null) {
            throw new BusinessException(ErrorCode.DOC_UNSUPPORTED_TYPE,
                    "不支持的音频格式（支持 webm、wav、ogg、mp3、m4a），请重新录制或改用文字输入");
        }
        byte[] data;
        try {
            data = file.getBytes();
        } catch (IOException error) {
            throw new BusinessException(ErrorCode.PROFILE_PARSE_FAILED,
                    "音频读取失败，请重新录制或改用文字输入");
        }
        if (data.length == 0 || data.length > MAX_AUDIO_BYTES) {
            throw new BusinessException(ErrorCode.PROFILE_PARSE_FAILED,
                    "音频数据为空或超出限制，请重新录制或改用文字输入");
        }
        if (!magicMatches(kind, data)) {
            throw new BusinessException(ErrorCode.PROFILE_PARSE_FAILED,
                    "音频文件已损坏或格式与类型不符，请重新录制或改用文字输入");
        }
        String filename = safeFilename(file.getOriginalFilename(), kind);
        return new SttAudio(data, filename, mime);
    }

    private static String normalizeMime(String contentType) {
        if (contentType == null) {
            return "";
        }
        int semicolon = contentType.indexOf(';');
        String base = semicolon >= 0 ? contentType.substring(0, semicolon) : contentType;
        return base.trim().toLowerCase(Locale.ROOT);
    }

    private static String extensionOf(String filename) {
        if (filename == null) {
            return null;
        }
        int dot = filename.lastIndexOf('.');
        if (dot < 0 || dot == filename.length() - 1) {
            return null;
        }
        return filename.substring(dot + 1).toLowerCase(Locale.ROOT);
    }

    static boolean magicMatches(String kind, byte[] data) {
        return switch (kind) {
            case "webm" -> data.length >= 4 && data[0] == 0x1A && data[1] == 0x45
                    && data[2] == (byte) 0xDF && data[3] == (byte) 0xA3;
            case "ogg" -> data.length >= 4 && data[0] == 'O' && data[1] == 'g'
                    && data[2] == 'g' && data[3] == 'S';
            case "wav" -> data.length >= 12 && data[0] == 'R' && data[1] == 'I'
                    && data[2] == 'F' && data[3] == 'F'
                    && data[8] == 'W' && data[9] == 'A' && data[10] == 'V' && data[11] == 'E';
            case "mp3" -> data.length >= 3 && ((data[0] == 'I' && data[1] == 'D' && data[2] == '3')
                    || ((data[0] & 0xFF) == 0xFF && (data[1] & 0xE0) == 0xE0));
            case "mp4", "m4a" -> data.length >= 12 && data[4] == 'f' && data[5] == 't'
                    && data[6] == 'y' && data[7] == 'p';
            default -> false;
        };
    }

    private static String safeFilename(String original, String kind) {
        String base = original == null ? "" : original;
        int slash = Math.max(base.lastIndexOf('/'), base.lastIndexOf('\\'));
        if (slash >= 0) {
            base = base.substring(slash + 1);
        }
        base = base.replaceAll("[\\p{Cntrl}\"<>|:*?]", "_").trim();
        if (base.isEmpty()) {
            base = "audio." + ("mp4".equals(kind) || "m4a".equals(kind) ? "m4a" : kind);
        }
        return base.length() <= 100 ? base : base.substring(base.length() - 100);
    }

    private static BusinessException validation(String field, String message) {
        return new BusinessException(ErrorCode.COMMON_VALIDATION_FAILED, "参数校验失败",
                Map.of("fields", java.util.List.of(Map.of("field", field, "message", message))));
    }
}
