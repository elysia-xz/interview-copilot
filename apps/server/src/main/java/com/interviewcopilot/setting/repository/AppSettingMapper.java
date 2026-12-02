package com.interviewcopilot.setting.repository;

import java.util.List;

import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import com.interviewcopilot.setting.entity.AppSetting;

/** {@code app_setting} 最小数据访问（完整 CRUD 在 TASK-025 扩展）。 */
@Mapper
public interface AppSettingMapper {

    @Select("SELECT setting_key, setting_value, updated_at FROM app_setting ORDER BY setting_key")
    List<AppSetting> listAll();

    @Select("SELECT setting_key, setting_value, updated_at FROM app_setting WHERE setting_key = #{key}")
    AppSetting findByKey(@Param("key") String key);

    @Select("SELECT COUNT(*) FROM app_setting")
    int count();

    @Insert("""
            INSERT INTO app_setting (setting_key, setting_value, updated_at)
            VALUES (#{settingKey}, #{settingValue}, COALESCE(#{updatedAt}, strftime('%Y-%m-%dT%H:%M:%fZ','now')))
            ON CONFLICT(setting_key) DO UPDATE SET
                setting_value = excluded.setting_value,
                updated_at    = excluded.updated_at
            """)
    int upsert(AppSetting setting);
}
