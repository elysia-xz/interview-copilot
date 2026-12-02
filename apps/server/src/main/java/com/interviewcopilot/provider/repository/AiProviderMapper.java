package com.interviewcopilot.provider.repository;

import java.util.List;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import com.interviewcopilot.provider.entity.AiProvider;

/** {@code ai_provider} 最小数据访问（完整 CRUD 在 TASK-017 扩展）。 */
@Mapper
public interface AiProviderMapper {

    @Select("SELECT * FROM ai_provider WHERE id = #{id}")
    AiProvider findById(@Param("id") long id);

    @Select("SELECT * FROM ai_provider WHERE code = #{code}")
    AiProvider findByCode(@Param("code") String code);

    @Select("SELECT * FROM ai_provider ORDER BY sort_order, id")
    List<AiProvider> listAll();

    @Select("SELECT COUNT(*) FROM ai_provider")
    int count();

    @Select("SELECT * FROM ai_provider WHERE is_builtin = 1 ORDER BY sort_order, id")
    List<AiProvider> listBuiltin();
}
