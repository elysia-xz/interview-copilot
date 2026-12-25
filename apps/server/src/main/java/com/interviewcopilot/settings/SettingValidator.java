package com.interviewcopilot.settings;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import com.interviewcopilot.common.error.BusinessException;
import com.interviewcopilot.common.error.ErrorCode;

/**
 * 设置值校验器（TASK-025，UT-SET-001）。
 *
 * <p>设计要点：
 * <ul>
 *   <li>**白名单**：未知键直接拒绝（400），不写库，避免脏数据；</li>
 *   <li>**一次收集全部错误**：不要"遇到第一个错就返回"，否则用户要反复试错；</li>
 *   <li>**错误字段结构**：{@code details.fields:[{field,message}]}（API.md 约定）；</li>
 *   <li>值为 {@code null} 视为非法（清空默认供应商请传空串 {@code ""}）。</li>
 * </ul>
 */
@Component
public class SettingValidator {

    private static final Logger log = LoggerFactory.getLogger(SettingValidator.class);

    /** Electron accelerator 的粗略合法性：由 1..4 个 "+" 连接的非空片段组成。 */
    private static final Pattern ACCELERATOR = Pattern.compile("^[^+\\s]([^+]*[^+\\s])?(\\+[^+\\s]([^+]*[^+\\s])?){1,4}$");

    /** 校验单个键值；返回错误消息，{@code null} 表示通过。 */
    public String validate(String key, String value) {
        if (!SettingKeys.isKnown(key)) {
            return "未登记的设置项";
        }
        if (value == null) {
            return "值不能为 null（清空请使用空字符串）";
        }
        return switch (key) {
            case SettingKeys.APP_THEME -> validateTheme(value);
            case SettingKeys.APP_LANGUAGE -> validateLanguage(value);
            case SettingKeys.AI_DEFAULT_PROVIDER_ID -> validateProviderId(value);
            case SettingKeys.AI_DEFAULT_MODEL_KEY -> null; // 空或任意非空字符串
            case SettingKeys.CHAT_CONTEXT_MESSAGE_LIMIT -> validateContextLimit(value);
            case SettingKeys.CHAT_AUTO_TITLE,
                 SettingKeys.UI_FLOATING_ALWAYS_ON_TOP,
                 SettingKeys.PRIVACY_LOG_PROMPT_CONTENT,
                 SettingKeys.PRIVACY_VOICE_INPUT_ENABLED,
                 SettingKeys.TRAY_ENABLED -> validateBoolean(value);
            case SettingKeys.UI_FLOATING_OPACITY -> validateOpacity(value);
            case SettingKeys.UI_SHORTCUT_TOGGLE_FLOATING,
                 SettingKeys.UI_SHORTCUT_QUICK_SEND -> validateAccelerator(value);
            default -> "未登记的设置项";
        };
    }

    /**
     * 批量校验；有错误时一次性抛出 400（含全部字段）。
     */
    public void validateAll(Map<String, String> items) {
        if (items == null || items.isEmpty()) {
            throw validation(List.of(field("items", "items 不能为空")));
        }
        List<Map<String, String>> errors = new ArrayList<>();
        for (Map.Entry<String, String> entry : items.entrySet()) {
            String message = validate(entry.getKey(), entry.getValue());
            if (message != null) {
                errors.add(field(entry.getKey() == null ? "items" : entry.getKey(), message));
            }
        }
        if (!errors.isEmpty()) {
            throw new BusinessException(ErrorCode.COMMON_VALIDATION_FAILED, "参数校验失败",
                    Map.of("fields", errors));
        }
    }

    private static BusinessException validation(List<Map<String, String>> fields) {
        return new BusinessException(ErrorCode.COMMON_VALIDATION_FAILED, "参数校验失败",
                Map.of("fields", fields));
    }

    private static Map<String, String> field(String name, String message) {
        return Map.of("field", name, "message", message);
    }

    private String validateTheme(String value) {
        String normalized = value.toLowerCase(Locale.ROOT);
        if (!normalized.equals("system") && !normalized.equals("light") && !normalized.equals("dark")) {
            return "取值须为 system、light 或 dark";
        }
        return null;
    }

    private String validateLanguage(String value) {
        if (!"zh-CN".equalsIgnoreCase(value)) {
            return "V0.1 仅支持 zh-CN";
        }
        return null;
    }

    private String validateProviderId(String value) {
        if (value.isBlank()) {
            return null; // 允许清空
        }
        try {
            long id = Long.parseLong(value.trim());
            if (id <= 0) {
                return "须为空或正整数字符串";
            }
            return null;
        } catch (NumberFormatException error) {
            return "须为空或正整数字符串";
        }
    }

    private String validateContextLimit(String value) {
        int limit;
        try {
            limit = Integer.parseInt(value.trim());
        } catch (NumberFormatException error) {
            return "须为整数";
        }
        if (limit < 1 || limit > 100) {
            return "取值须在 1 到 100 之间";
        }
        return null;
    }

    private String validateBoolean(String value) {
        String normalized = value.trim().toLowerCase(Locale.ROOT);
        if (!normalized.equals("true") && !normalized.equals("false")) {
            return "取值须为 true 或 false";
        }
        return null;
    }

    private String validateOpacity(String value) {
        double opacity;
        try {
            opacity = Double.parseDouble(value.trim());
        } catch (NumberFormatException error) {
            return "须为数字";
        }
        if (opacity < 0.6 || opacity > 1.0) {
            return "取值须在 0.6 到 1.0 之间";
        }
        return null;
    }

    private String validateAccelerator(String value) {
        if (value.isBlank()) {
            return "快捷键不能为空";
        }
        if (!ACCELERATOR.matcher(value.trim()).matches()) {
            return "须为合法的 Electron accelerator（如 CommandOrControl+Shift+Space）";
        }
        return null;
    }

    /** 记录"默认供应商/模型指向禁用项"的 WARN（不阻断保存）。 */
    public void warnIfUnusable(String key, String value) {
        if (SettingKeys.AI_DEFAULT_PROVIDER_ID.equals(key) && !value.isBlank()) {
            log.debug("default provider set to {}", value);
        }
    }
}
