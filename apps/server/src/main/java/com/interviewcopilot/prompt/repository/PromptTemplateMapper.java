package com.interviewcopilot.prompt.repository;

import java.util.List;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import com.interviewcopilot.prompt.entity.PromptTemplate;

/** {@code prompt_template} 最小数据访问（完整 CRUD 在 TASK-024 扩展）。 */
@Mapper
public interface PromptTemplateMapper {

    @Select("SELECT * FROM prompt_template WHERE code = #{code}")
    PromptTemplate findByCode(@Param("code") String code);

    @Select("SELECT * FROM prompt_template ORDER BY id")
    List<PromptTemplate> listAll();

    @Select("SELECT COUNT(*) FROM prompt_template")
    int count();
}
