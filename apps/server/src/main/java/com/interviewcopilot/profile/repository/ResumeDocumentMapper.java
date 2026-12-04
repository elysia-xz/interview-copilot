package com.interviewcopilot.profile.repository;

import java.util.List;

import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import com.interviewcopilot.profile.entity.ResumeDocument;

/**
 * {@code resume_document} 数据访问（TASK-066）。
 *
 * <p>列表查询**不返回** {@code content_text}，避免把整份简历带进列表接口（隐私 + 体积）。
 */
@Mapper
public interface ResumeDocumentMapper {

    @Insert("""
            INSERT INTO resume_document
                (title, source_type, file_name, file_size, content_text, parse_status, parse_error, is_active)
            VALUES
                (#{title}, #{sourceType}, #{fileName}, #{fileSize}, #{contentText}, #{parseStatus},
                 #{parseError}, COALESCE(#{isActive}, 1))
            """)
    @Options(useGeneratedKeys = true, keyProperty = "id", keyColumn = "id")
    int insert(ResumeDocument document);

    /** 详情（含正文）。 */
    @Select("SELECT * FROM resume_document WHERE id = #{id}")
    ResumeDocument findById(@Param("id") long id);

    /** 列表（不含正文，避免大字段传输）。 */
    @Select("""
            SELECT id, profile_id, title, source_type, file_name, file_size,
                   parse_status, parse_error, is_active, created_at, updated_at
            FROM resume_document
            ORDER BY is_active DESC, created_at DESC
            """)
    List<ResumeDocument> listSummary();

    @Update("""
            UPDATE resume_document
            SET title = COALESCE(#{title}, title),
                is_active = COALESCE(#{isActive}, is_active),
                updated_at = strftime('%Y-%m-%dT%H:%M:%fZ','now')
            WHERE id = #{id}
            """)
    int updateMeta(@Param("id") long id, @Param("title") String title, @Param("isActive") Boolean isActive);

    /** 只允许一份简历处于激活状态。 */
    @Update("UPDATE resume_document SET is_active = 0 WHERE id <> #{id} AND is_active = 1")
    int deactivateOthers(@Param("id") long id);

    /** 物理删除；事实/项目/工作经历由外键 ON DELETE CASCADE 一并清理。 */
    @Delete("DELETE FROM resume_document WHERE id = #{id}")
    int deleteById(@Param("id") long id);

    @Select("SELECT COUNT(*) FROM resume_document")
    int countAll();
}
