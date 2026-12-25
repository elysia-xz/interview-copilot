package com.interviewcopilot.interview.dto;

/**
 * 两次训练并列对比（TASK-090）。
 *
 * <p>只并列展示两场训练各自已保存的报告；**不计算分数差值、不绘制/推断进步曲线**。
 */
public record TrainingComparisonResponse(
        long leftId,
        long rightId,
        TrainingReportResponse left,
        TrainingReportResponse right,
        String notice) {
}
