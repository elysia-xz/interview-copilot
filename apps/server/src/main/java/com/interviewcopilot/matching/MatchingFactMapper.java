package com.interviewcopilot.matching;

import java.util.List;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/**
 * 匹配引擎读取事实信号（TASK-073）。
 *
 * <p>只读查询；不写任何表。读取范围：
 * <ul>
 *   <li>`DELETED` 事实**不参与**（用户删除即失效）；</li>
 *   <li>`AI_INFERRED` / `GENERAL_KNOWLEDGE` 永不作为"用户做过"的依据；</li>
 *   <li>`REJECTED` 事实会读出来，但仅用于判断"用户已确认缺口"，
 *       不会被当作证据或写入 `fact_ids`；</li>
 *   <li>`tech_terms` 参与关键词匹配。</li>
 * </ul>
 */
@Mapper
public interface MatchingFactMapper {

    /** 事实信号（供纯算法引擎使用）。 */
    record FactSignal(
            long id,
            String category,
            String content,
            String techTerms,
            String confirmStatus,
            String sourceType) {
    }

    @Select("""
            SELECT id, category, content, tech_terms, confirm_status, source_type
            FROM project_fact
            WHERE resume_id = #{resumeId}
              AND confirm_status <> 'DELETED'
              AND source_type NOT IN ('AI_INFERRED','GENERAL_KNOWLEDGE')
            ORDER BY id
            """)
    List<FactSignal> listSignals(@Param("resumeId") long resumeId);
}
