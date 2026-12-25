package com.interviewcopilot.evidence;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/** 事实核查器只读查询（TASK-078）；不读简历全文。 */
@Mapper
public interface AnswerFactMapper {

    @Select("""
            SELECT id, resume_id, category, content, tech_terms, source_type, confirm_status
            FROM project_fact
            WHERE id = #{id}
            """)
    AnswerFactRow findById(@Param("id") long id);
}
