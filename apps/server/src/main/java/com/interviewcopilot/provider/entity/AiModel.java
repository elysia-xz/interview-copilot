package com.interviewcopilot.provider.entity;

/**
 * 表 {@code ai_model} 的实体（字段与 V1__init_schema.sql 列名一一对应，camelCase）。
 *
 * <p>可变 POJO：MyBatis 依赖 setter 映射，且插入后可回填主键。
 */
public class AiModel {

    private Long id;
    private Long providerId;
    private String modelKey;
    private String displayName;
    private Integer contextWindow;
    private Integer maxOutputTokens;
    private Integer supportsStream;
    private Integer supportsReasoning;
    private Double defaultTemperature;
    private Integer isDefault;
    private Integer enabled;
    private Integer sortOrder;
    private String createdAt;
    private String updatedAt;

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public Long getProviderId() {
        return providerId;
    }

    public void setProviderId(Long providerId) {
        this.providerId = providerId;
    }

    public String getModelKey() {
        return modelKey;
    }

    public void setModelKey(String modelKey) {
        this.modelKey = modelKey;
    }

    public String getDisplayName() {
        return displayName;
    }

    public void setDisplayName(String displayName) {
        this.displayName = displayName;
    }

    public Integer getContextWindow() {
        return contextWindow;
    }

    public void setContextWindow(Integer contextWindow) {
        this.contextWindow = contextWindow;
    }

    public Integer getMaxOutputTokens() {
        return maxOutputTokens;
    }

    public void setMaxOutputTokens(Integer maxOutputTokens) {
        this.maxOutputTokens = maxOutputTokens;
    }

    public Integer getSupportsStream() {
        return supportsStream;
    }

    public void setSupportsStream(Integer supportsStream) {
        this.supportsStream = supportsStream;
    }

    public Integer getSupportsReasoning() {
        return supportsReasoning;
    }

    public void setSupportsReasoning(Integer supportsReasoning) {
        this.supportsReasoning = supportsReasoning;
    }

    public Double getDefaultTemperature() {
        return defaultTemperature;
    }

    public void setDefaultTemperature(Double defaultTemperature) {
        this.defaultTemperature = defaultTemperature;
    }

    public Integer getIsDefault() {
        return isDefault;
    }

    public void setIsDefault(Integer isDefault) {
        this.isDefault = isDefault;
    }

    public Integer getEnabled() {
        return enabled;
    }

    public void setEnabled(Integer enabled) {
        this.enabled = enabled;
    }

    public Integer getSortOrder() {
        return sortOrder;
    }

    public void setSortOrder(Integer sortOrder) {
        this.sortOrder = sortOrder;
    }

    public String getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(String createdAt) {
        this.createdAt = createdAt;
    }

    public String getUpdatedAt() {
        return updatedAt;
    }

    public void setUpdatedAt(String updatedAt) {
        this.updatedAt = updatedAt;
    }
}
