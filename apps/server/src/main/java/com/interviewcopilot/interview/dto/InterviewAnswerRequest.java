package com.interviewcopilot.interview.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** 提交候选人回答（TASK-082）。 */
public record InterviewAnswerRequest(
        @NotBlank(message = "answer 不能为空")
        @Size(max = 10000, message = "answer 不能超过 10000 字符")
        String answer) {
}
