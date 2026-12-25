-- V9：V0.2 语音输入总开关（TASK-087 / ADR-026 §2.4）
--
-- 默认关闭：未开启时不请求麦克风权限；开启后仍需在面试创建时显式选择 STT 供应商才可使用语音。
-- 只新增一个设置键；不修改既有 12 个设置值。

INSERT INTO app_setting (setting_key, setting_value)
VALUES ('privacy.voiceInputEnabled', 'false');
