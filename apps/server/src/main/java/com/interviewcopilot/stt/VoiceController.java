package com.interviewcopilot.stt;

import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import com.interviewcopilot.common.api.ApiResponse;
import com.interviewcopilot.stt.dto.VoiceSttResponse;

/**
 * 语音转文字端点（TASK-085）。
 *
 * <p>`POST /voice/stt`：multipart/form-data，`audio` 文件必填、`interviewId`/`providerId`/`speaker` 可选。
 * 音频只在内存中处理，不落盘；不新增 IPC 通道（TASK-086 的录音在渲染层 getUserMedia）。
 */
@RestController
@RequestMapping("/voice")
public class VoiceController {

    private final VoiceSttService voiceSttService;

    public VoiceController(VoiceSttService voiceSttService) {
        this.voiceSttService = voiceSttService;
    }

    @PostMapping(value = "/stt", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ApiResponse<VoiceSttResponse> stt(
            @RequestParam("audio") MultipartFile audio,
            @RequestParam(name = "interviewId", required = false) Long interviewId,
            @RequestParam(name = "providerId", required = false) Long providerId,
            @RequestParam(name = "speaker", required = false) String speaker) {
        return ApiResponse.ok(voiceSttService.transcribe(audio, interviewId, providerId, speaker));
    }
}
