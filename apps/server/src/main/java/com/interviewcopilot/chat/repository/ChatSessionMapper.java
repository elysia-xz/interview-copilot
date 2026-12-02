package com.interviewcopilot.chat.repository;

import java.util.List;

import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import com.interviewcopilot.chat.entity.ChatSession;

/** {@code chat_session} 最小数据访问（完整 CRUD 在 TASK-026 扩展）。 */
@Mapper
public interface ChatSessionMapper {

    @Select("SELECT * FROM chat_session WHERE id = #{id}")
    ChatSession findById(@Param("id") long id);

    @Select("""
            SELECT * FROM chat_session
            WHERE archived = #{archived}
            ORDER BY pinned DESC, COALESCE(last_message_at, created_at) DESC
            LIMIT #{size} OFFSET #{offset}
            """)
    List<ChatSession> page(@Param("archived") int archived, @Param("offset") int offset, @Param("size") int size);

    @Select("SELECT COUNT(*) FROM chat_session WHERE archived = #{archived}")
    int countByArchived(@Param("archived") int archived);

    @Insert("""
            INSERT INTO chat_session
                (title, scene, provider_id, model_key, prompt_code, system_prompt,
                 message_count, pinned, archived, created_at, updated_at, last_message_at)
            VALUES
                (#{title},
                 COALESCE(#{scene}, 'QA'),
                 #{providerId},
                 #{modelKey},
                 #{promptCode},
                 #{systemPrompt},
                 COALESCE(#{messageCount}, 0),
                 COALESCE(#{pinned}, 0),
                 COALESCE(#{archived}, 0),
                 COALESCE(#{createdAt}, strftime('%Y-%m-%dT%H:%M:%fZ','now')),
                 COALESCE(#{updatedAt}, strftime('%Y-%m-%dT%H:%M:%fZ','now')),
                 #{lastMessageAt})
            """)
    @Options(useGeneratedKeys = true, keyProperty = "id", keyColumn = "id")
    int insert(ChatSession session);

    @Update("""
            UPDATE chat_session
               SET title = #{title},
                   updated_at = strftime('%Y-%m-%dT%H:%M:%fZ','now')
             WHERE id = #{id}
            """)
    int updateTitle(@Param("id") long id, @Param("title") String title);

    @Delete("DELETE FROM chat_session WHERE id = #{id}")
    int deleteById(@Param("id") long id);
}
