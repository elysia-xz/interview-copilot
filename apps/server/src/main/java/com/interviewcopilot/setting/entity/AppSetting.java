package com.interviewcopilot.setting.entity;

/**
 * 表 {@code app_setting} 的实体（字段与 V1__init_schema.sql 列名一一对应，camelCase）。
 *
 * <p>主键为 {@code setting_key}（TEXT），无自增 id。
 */
public class AppSetting {

    private String settingKey;
    private String settingValue;
    private String updatedAt;

    public String getSettingKey() {
        return settingKey;
    }

    public void setSettingKey(String settingKey) {
        this.settingKey = settingKey;
    }

    public String getSettingValue() {
        return settingValue;
    }

    public void setSettingValue(String settingValue) {
        this.settingValue = settingValue;
    }

    public String getUpdatedAt() {
        return updatedAt;
    }

    public void setUpdatedAt(String updatedAt) {
        this.updatedAt = updatedAt;
    }
}
