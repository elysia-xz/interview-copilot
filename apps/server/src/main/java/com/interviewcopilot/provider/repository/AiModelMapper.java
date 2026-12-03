package com.interviewcopilot.provider.repository;

import java.util.List;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import com.interviewcopilot.provider.dto.AggregatedModelResponse;
import com.interviewcopilot.provider.entity.AiModel;

/**
 * {@code ai_model} 数据访问（TASK-018）。
 *
 * <p>读用注解；写与聚合查询在 {@code mapper/provider/ModelMapper.xml}。
 */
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

    /** 按 (provider_id, model_key) 查重。 */
    @Select("SELECT * FROM ai_model WHERE provider_id = #{providerId} AND model_key = #{modelKey}")
    AiModel findByProviderAndKey(
            @Param("providerId") long providerId, @Param("modelKey") String modelKey);

    /**
     * 按 model_key 取第一个匹配模型（用于上下文预算估算；V0.1 模型 key 通常唯一）。
     */
    @Select("SELECT * FROM ai_model WHERE model_key = #{modelKey} ORDER BY id LIMIT 1")
    AiModel findFirstByModelKey(@Param("modelKey") String modelKey);

    /** 新增（XML，回填主键）。 */
    int insert(AiModel model);

    /** 部分更新（XML 动态 SET）。 */
    int update(AiModel model);

    /** 删除（XML）。 */
    int deleteById(@Param("id") long id);

    /** 清除某供应商的默认标记（设置新默认前调用）。 */
    int clearDefault(@Param("providerId") long providerId);

    /** 聚合模型视图（XML）：仅启用供应商；{@code enabledOnly=true} 时再过滤启用模型。 */
    List<AggregatedModelResponse> listAggregated(@Param("enabledOnly") boolean enabledOnly);
}
