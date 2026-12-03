package com.interviewcopilot.settings;

import java.util.LinkedHashMap;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.interviewcopilot.provider.repository.AiProviderMapper;
import com.interviewcopilot.setting.entity.AppSetting;
import com.interviewcopilot.setting.repository.AppSettingMapper;

/**
 * 设置读写服务（TASK-025，API.md §5.2）。
 *
 * <p>读取语义：
 * <ul>
 *   <li>先取库中全部行；</li>
 *   <li>再与 {@link SettingKeys#DEFAULTS} 合并：**库中缺失的键用默认值补齐**（只读回退，不写库）；</li>
 *   <li>返回 12 个键的稳定顺序（默认键按定义顺序，额外键排在后面）。</li>
 * </ul>
 *
 * <p>写入语义：
 * <ul>
 *   <li>先整体校验（未知键/非法值 → 400，且**一个都不写**）；</li>
 *   <li>事务内逐键 upsert；</li>
 *   <li>返回更新后的全量设置（与 GET 形状一致）。</li>
 * </ul>
 */
@Service
public class SettingService {

    private static final Logger log = LoggerFactory.getLogger(SettingService.class);

    private final AppSettingMapper settingMapper;
    private final SettingValidator validator;
    private final AiProviderMapper providerMapper;
    private final com.interviewcopilot.provider.repository.AiModelMapper modelMapper;

    public SettingService(
            AppSettingMapper settingMapper,
            SettingValidator validator,
            AiProviderMapper providerMapper,
            com.interviewcopilot.provider.repository.AiModelMapper modelMapper) {
        this.settingMapper = settingMapper;
        this.validator = validator;
        this.providerMapper = providerMapper;
        this.modelMapper = modelMapper;
    }

    /** 全量读取（缺失键用默认值回退）。 */
    public Map<String, String> getAll() {
        Map<String, String> stored = new LinkedHashMap<>();
        for (AppSetting row : settingMapper.listAll()) {
            stored.put(row.getSettingKey(), row.getSettingValue());
        }
        Map<String, String> result = new LinkedHashMap<>();
        // 1) 按白名单顺序输出默认键（保证响应顺序稳定、前端 diff 友好）
        for (Map.Entry<String, String> entry : SettingKeys.DEFAULTS.entrySet()) {
            String key = entry.getKey();
            result.put(key, stored.getOrDefault(key, entry.getValue()));
        }
        // 2) 库中存在的其它键（当前无，保留前向兼容）
        for (Map.Entry<String, String> entry : stored.entrySet()) {
            result.putIfAbsent(entry.getKey(), entry.getValue());
        }
        return result;
    }

    /** 读取单个键（含默认回退）。 */
    public String get(String key) {
        AppSetting row = settingMapper.findByKey(key);
        if (row != null) {
            return row.getSettingValue();
        }
        return SettingKeys.DEFAULTS.get(key);
    }

    /**
     * 部分更新。
     *
     * @param items 只包含需要变更的键
     * @return 更新后的全量设置
     * @throws com.interviewcopilot.common.error.BusinessException 校验失败（400）
     */
    @Transactional
    public Map<String, String> update(Map<String, String> items) {
        validator.validateAll(items);

        for (Map.Entry<String, String> entry : items.entrySet()) {
            String key = entry.getKey();
            String value = normalize(key, entry.getValue());
            AppSetting setting = new AppSetting();
            setting.setSettingKey(key);
            setting.setSettingValue(value);
            settingMapper.upsert(setting);
            validator.warnIfUnusable(key, value);
        }

        warnIfDefaultReferencesUnusable(items);
        // 不打印设置值：ai.defaultModelKey 等虽非密钥，但仍属用户配置，日志保持最小化
        log.info("settings updated (keys={})", items.keySet());
        return getAll();
    }

    /** 规范化：去首尾空白；布尔统一小写；主题小写。 */
    private static String normalize(String key, String value) {
        String trimmed = value == null ? "" : value.trim();
        return switch (key) {
            // 主题与布尔值统一小写，保证 DB 中只有一种表示（前端按字符串比较）
            case SettingKeys.APP_THEME,
                 SettingKeys.CHAT_AUTO_TITLE, SettingKeys.UI_FLOATING_ALWAYS_ON_TOP,
                 SettingKeys.PRIVACY_LOG_PROMPT_CONTENT, SettingKeys.TRAY_ENABLED ->
                    trimmed.toLowerCase(java.util.Locale.ROOT);
            default -> trimmed;
        };
    }

    /**
     * 默认供应商/模型指向禁用项时记录 WARN（不阻断，API.md 允许指向禁用项）。
     */
    private void warnIfDefaultReferencesUnusable(Map<String, String> items) {
        String providerId = items.get(SettingKeys.AI_DEFAULT_PROVIDER_ID);
        if (providerId != null && !providerId.isBlank()) {
            try {
                var provider = providerMapper.findById(Long.parseLong(providerId));
                if (provider == null) {
                    log.warn("default provider id does not exist; kept as-is per contract");
                } else if (provider.getEnabled() == null || provider.getEnabled() != 1) {
                    log.warn("default provider is disabled; kept as-is per contract");
                }
            } catch (NumberFormatException ignored) {
                // 已由校验器拦截
            }
        }
        String modelKey = items.get(SettingKeys.AI_DEFAULT_MODEL_KEY);
        if (modelKey != null && !modelKey.isBlank()) {
            var model = modelMapper.findFirstByModelKey(modelKey);
            if (model == null) {
                log.warn("default model key does not exist; kept as-is per contract");
            } else if (model.getEnabled() == null || model.getEnabled() != 1) {
                log.warn("default model is disabled; kept as-is per contract");
            }
        }
    }
}
