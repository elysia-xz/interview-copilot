package com.interviewcopilot.provider.repository;

import java.util.List;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import com.interviewcopilot.provider.entity.AiProvider;

/**
 * {@code ai_provider} 数据访问。
 *
 * <p>读操作使用注解；写操作（insert/update/deleteById/countAll）在
 * {@code resources/mapper/provider/ProviderMapper.xml} 中定义（动态 SQL 更清晰）。
 */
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

    /** 新增（XML 实现，回填自增主键）。 */
    int insert(AiProvider provider);

    /** 部分更新（XML 实现，动态 SET）。 */
    int update(AiProvider provider);

    /** 删除（XML 实现；{@code ai_model} 由外键级联删除）。 */
    int deleteById(@Param("id") long id);
}
