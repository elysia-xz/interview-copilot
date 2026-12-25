package com.interviewcopilot.interview;

import java.util.List;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import com.interviewcopilot.common.error.BusinessException;
import com.interviewcopilot.common.error.ErrorCode;
import com.interviewcopilot.interview.dto.TrainingComparisonResponse;
import com.interviewcopilot.interview.dto.TrainingHistoryItem;
import com.interviewcopilot.interview.dto.TrainingReportResponse;

/**
 * 历史训练记录与两次并列对比（TASK-090）。
 *
 * <p>只读取已保存的数据：`chat_session`+`interview_session`+`interview_evaluation`。
 * 删除会话（含 DISCARD 结束、用户删除 SAVE 会话）会级联删除面试记录与评价，
 * 历史列表与对比接口都不会残留或引用已删除记录。
 * **不虚构进步曲线**：对比只返回两份报告 + 说明，不提供分数差值/趋势/排名。
 */
@Service
public class TrainingHistoryService {

    public static final String COMPARE_NOTICE =
            "两场训练仅并列展示各自已保存的评价、盲区与建议；不计算分数差值、不绘制进步曲线，也不推断能力提升。";

    private final JdbcTemplate jdbc;
    private final TrainingReportService reportService;

    public TrainingHistoryService(JdbcTemplate jdbc, TrainingReportService reportService) {
        this.jdbc = jdbc;
        this.reportService = reportService;
    }

    /** 历史训练记录（按开始时间倒序；已删除会话不会出现）。 */
    public List<TrainingHistoryItem> list() {
        return jdbc.query("""
                SELECT i.id, c.title, i.user_role, i.status, i.transcript_retention,
                       i.started_at, i.ended_at,
                       (SELECT COUNT(DISTINCT e.turn_no) FROM interview_evaluation e
                         WHERE e.interview_id = i.id) AS evaluated_turns
                FROM interview_session i
                JOIN chat_session c ON c.id = i.session_id
                ORDER BY i.started_at DESC, i.id DESC
                """, (rs, rowNum) -> {
            int evaluatedTurns = rs.getInt("evaluated_turns");
            return new TrainingHistoryItem(
                    rs.getLong("id"),
                    rs.getString("title"),
                    rs.getString("user_role") == null ? "CANDIDATE" : rs.getString("user_role"),
                    rs.getString("status"),
                    rs.getString("transcript_retention"),
                    rs.getString("started_at"),
                    rs.getString("ended_at"),
                    evaluatedTurns,
                    evaluatedTurns > 0);
        });
    }

    /** 两次训练并列对比（仅展示已有报告，不虚构趋势）。任一记录不存在/已删除 → 404。 */
    public TrainingComparisonResponse compare(long leftId, long rightId) {
        if (leftId <= 0 || rightId <= 0) {
            throw new BusinessException(ErrorCode.COMMON_VALIDATION_FAILED, "left 与 right 须为正整数");
        }
        TrainingReportResponse left = existingReport(leftId);
        TrainingReportResponse right = existingReport(rightId);
        return new TrainingComparisonResponse(leftId, rightId, left, right, COMPARE_NOTICE);
    }

    private TrainingReportResponse existingReport(long id) {
        Integer count = jdbc.queryForObject(
                "SELECT COUNT(*) FROM interview_session WHERE id = ?", Integer.class, id);
        if (count == null || count == 0) {
            throw new BusinessException(ErrorCode.COMMON_NOT_FOUND, "训练记录不存在或已删除");
        }
        return reportService.report(id);
    }
}
