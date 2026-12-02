package com.interviewcopilot.provider.repository;

import java.util.List;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import com.interviewcopilot.provider.entity.AiModel;

/** {@code ai_model} 最小数据访问（完整 CRUD 在 TASK-018 扩展）。 */
@Mapper
public interface AiModelMapper {

    @Select("SELECT * FROM ai_model WHERE id = #{id}")
    AiModel findById(@Param("id") long id);

    @Select("SELECT * FROM ai_model WHERE provider_id = #{providerId} ORDER BY sort_order, id")
    List<AiModel> listByProviderId(@Param("providerId") long providerId);

    @Select("SELECT COUNT(*) FROM ai_model")
    int count();

    /** 某供应商下的模型数量（列表页 modelCount）。 */
    @Select("SELECT COUNT(*) FROM ai_model WHERE provider_id = #{providerId}")
    int countByProviderId(@Param("providerId") long providerId);
}
