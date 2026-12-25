package com.interviewcopilot.stt.repository;

import java.util.List;

import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import com.interviewcopilot.stt.entity.SttProvider;

/** {@code stt_provider} 数据访问（TASK-084）。 */
@Mapper
public interface SttProviderMapper {

    @Select("SELECT * FROM stt_provider ORDER BY sort_order ASC, id ASC")
    List<SttProvider> listAll();

    @Select("SELECT * FROM stt_provider WHERE id = #{id}")
    SttProvider findById(@Param("id") long id);

    @Select("SELECT * FROM stt_provider WHERE code = #{code}")
    SttProvider findByCode(@Param("code") String code);

    @Insert("""
            INSERT INTO stt_provider
                (code, name, protocol, base_url, language, enabled, is_builtin, sort_order,
                 credential_ref, key_hint)
            VALUES
                (#{code}, #{name}, #{protocol}, #{baseUrl}, #{language},
                 COALESCE(#{enabled}, 1), 0, COALESCE(#{sortOrder}, 0),
                 #{credentialRef}, #{keyHint})
            """)
    @Options(useGeneratedKeys = true, keyProperty = "id", keyColumn = "id")
    int insert(SttProvider provider);

    /** 部分更新：null 字段不改；由调用方决定写入哪些字段。 */
    @Update("""
            <script>
            UPDATE stt_provider
            <set>
                <if test="name != null">name = #{name},</if>
                <if test="protocol != null">protocol = #{protocol},</if>
                <if test="baseUrl != null">base_url = #{baseUrl},</if>
                <if test="language != null">language = #{language},</if>
                <if test="languageClear">language = NULL,</if>
                <if test="enabled != null">enabled = #{enabled},</if>
                <if test="sortOrder != null">sort_order = #{sortOrder},</if>
                <if test="credentialRef != null">credential_ref = #{credentialRef},</if>
                <if test="keyHint != null">key_hint = #{keyHint},</if>
                <if test="keyHintClear">key_hint = NULL,</if>
                updated_at = strftime('%Y-%m-%dT%H:%M:%fZ','now')
            </set>
            WHERE id = #{id}
            </script>
            """)
    int update(
            @Param("id") long id,
            @Param("name") String name,
            @Param("protocol") String protocol,
            @Param("baseUrl") String baseUrl,
            @Param("language") String language,
            @Param("languageClear") boolean languageClear,
            @Param("enabled") Integer enabled,
            @Param("sortOrder") Integer sortOrder,
            @Param("credentialRef") String credentialRef,
            @Param("keyHint") String keyHint,
            @Param("keyHintClear") boolean keyHintClear);

    @Delete("DELETE FROM stt_provider WHERE id = #{id}")
    int deleteById(@Param("id") long id);
}
