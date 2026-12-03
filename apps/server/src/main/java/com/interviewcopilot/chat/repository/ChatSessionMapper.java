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

/**
 * {@code chat_session} 数据访问（TASK-007 建立最小集，TASK-026 补全）。
 *
 * <p>排序约定（API.md §5.6.2 设计补充）：
 * {@code pinned DESC → COALESCE(last_message_at, created_at) DESC → id DESC}。
 *
 * <p>注意：{@code ESCAPE} 用的是反斜杠，Java 文本块中必须写成 {@code '\\\\'}，
 * 否则 {@code '\'} 会被当作转义序列而生成 {@code ESCAPE ''}（SQLite 直接报错）。
 */
@Mapper
public interface ChatSessionMapper {

    @Select("SELECT * FROM chat_session WHERE id = #{id}")
    ChatSession findById(@Param("id") long id);

    /**
     * 旧版分页（仅按归档过滤），保留供既有测试与调用方使用。
     *
     * @deprecated 新代码请用 {@link #search}（支持 keyword），本方法仅为兼容保留。
     */
    @Deprecated
    @Select("""
            SELECT * FROM chat_session
            WHERE archived = #{archived}
            ORDER BY pinned DESC, COALESCE(last_message_at, created_at) DESC, id DESC
            LIMIT #{size} OFFSET #{offset}
            """)
    List<ChatSession> page(
            @Param("archived") int archived, @Param("offset") int offset, @Param("size") int size);

    /** 旧版归档计数（兼容保留）。 */
    @Select("SELECT COUNT(*) FROM chat_session WHERE archived = #{archived}")
    int countByArchived(@Param("archived") int archived);

    /** 分页查询：可选归档过滤 + 标题模糊搜索。 */
    @Select("""
            <script>
            SELECT * FROM chat_session
            <where>
                <if test="archived != null">archived = #{archived}</if>
                <if test="keyword != null and keyword != ''">AND title LIKE #{keyword} ESCAPE '\\'</if>
            </where>
            ORDER BY pinned DESC, COALESCE(last_message_at, created_at) DESC, id DESC
            LIMIT #{size} OFFSET #{offset}
            </script>
            """)
    List<ChatSession> search(
            @Param("archived") Integer archived,
            @Param("keyword") String keyword,
            @Param("offset") int offset,
            @Param("size") int size);

    /** 与 {@link #search} 同条件的总数。 */
    @Select("""
            <script>
            SELECT COUNT(*) FROM chat_session
            <where>
                <if test="archived != null">archived = #{archived}</if>
                <if test="keyword != null and keyword != ''">AND title LIKE #{keyword} ESCAPE '\\'</if>
            </where>
            </script>
            """)
    int countSearch(@Param("archived") Integer archived, @Param("keyword") String keyword);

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

    /**
     * 部分更新：{@code title}/{@code pinned}/{@code archived} 为 {@code null} 表示不改；
     * {@code systemPromptSet=true} 时才写 {@code system_prompt}（支持显式清空）。
     */
    @Update("""
            <script>
            UPDATE chat_session
            <set>
                <if test="title != null">title = #{title},</if>
                <if test="pinned != null">pinned = #{pinned},</if>
                <if test="archived != null">archived = #{archived},</if>
                <if test="systemPromptSet">system_prompt = #{systemPrompt},</if>
                updated_at = strftime('%Y-%m-%dT%H:%M:%fZ','now'),
            </set>
            WHERE id = #{id}
            </script>
            """)
    int patch(
            @Param("id") long id,
            @Param("title") String title,
            @Param("pinned") Integer pinned,
            @Param("archived") Integer archived,
            @Param("systemPrompt") String systemPrompt,
            @Param("systemPromptSet") boolean systemPromptSet);

    /** 消息变化后重算 message_count / last_message_at，并刷新 updated_at。 */
    @Update("""
            UPDATE chat_session
               SET message_count = (SELECT COUNT(*) FROM chat_message WHERE session_id = #{id}),
                   last_message_at = (SELECT MAX(created_at) FROM chat_message WHERE session_id = #{id}),
                   updated_at = strftime('%Y-%m-%dT%H:%M:%fZ','now')
             WHERE id = #{id}
            """)
    int refreshCounters(@Param("id") long id);

    @Delete("DELETE FROM chat_session WHERE id = #{id}")
    int deleteById(@Param("id") long id);
}
