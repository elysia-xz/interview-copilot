package com.interviewcopilot.settings;

import java.util.Map;

/**
 * 设置项白名单与默认值（TASK-025，API.md §5.2.1 / 基线 §6.2）。
 *
 * <p>为什么集中定义：默认值、取值范围、校验规则分散在 Service 与前端会导致
 * "后端能存、前端读不懂"的漂移。这里是唯一事实来源。
 *
 * <p>注意：**默认值只用于读取回退，不写库**。PUT 才持久化，避免"用户没改过却产生
 * 一堆 updated_at 变化的行"。
 */
public final class SettingKeys {

    private SettingKeys() {
    }

    public static final String APP_THEME = "app.theme";
    public static final String APP_LANGUAGE = "app.language";
    public static final String AI_DEFAULT_PROVIDER_ID = "ai.defaultProviderId";
    public static final String AI_DEFAULT_MODEL_KEY = "ai.defaultModelKey";
    public static final String CHAT_CONTEXT_MESSAGE_LIMIT = "chat.contextMessageLimit";
    public static final String CHAT_AUTO_TITLE = "chat.autoTitle";
    public static final String UI_FLOATING_OPACITY = "ui.floating.opacity";
    public static final String UI_FLOATING_ALWAYS_ON_TOP = "ui.floating.alwaysOnTop";
    public static final String UI_SHORTCUT_TOGGLE_FLOATING = "ui.shortcut.toggleFloating";
    public static final String UI_SHORTCUT_QUICK_SEND = "ui.shortcut.quickSend";
    public static final String PRIVACY_LOG_PROMPT_CONTENT = "privacy.logPromptContent";
    /** V0.2 TASK-087：语音输入总开关，默认关闭。 */
    public static final String PRIVACY_VOICE_INPUT_ENABLED = "privacy.voiceInputEnabled";
    public static final String TRAY_ENABLED = "tray.enabled";

    /** 12 个默认设置（与 Flyway V2 种子逐字一致，基线 §6.2）。 */
    public static final Map<String, String> DEFAULTS = Map.ofEntries(
            Map.entry(APP_THEME, "system"),
            Map.entry(APP_LANGUAGE, "zh-CN"),
            Map.entry(AI_DEFAULT_PROVIDER_ID, ""),
            Map.entry(AI_DEFAULT_MODEL_KEY, ""),
            Map.entry(CHAT_CONTEXT_MESSAGE_LIMIT, "20"),
            Map.entry(CHAT_AUTO_TITLE, "true"),
            Map.entry(UI_FLOATING_OPACITY, "0.92"),
            Map.entry(UI_FLOATING_ALWAYS_ON_TOP, "true"),
            Map.entry(UI_SHORTCUT_TOGGLE_FLOATING, "CommandOrControl+Shift+Space"),
            Map.entry(UI_SHORTCUT_QUICK_SEND, "CommandOrControl+Shift+Enter"),
            Map.entry(PRIVACY_LOG_PROMPT_CONTENT, "false"),
            Map.entry(PRIVACY_VOICE_INPUT_ENABLED, "false"),
            Map.entry(TRAY_ENABLED, "true"));

    public static boolean isKnown(String key) {
        return key != null && DEFAULTS.containsKey(key);
    }
}
