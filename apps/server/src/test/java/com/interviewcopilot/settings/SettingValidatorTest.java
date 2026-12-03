package com.interviewcopilot.settings;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.LinkedHashMap;
import java.util.Map;

import org.junit.jupiter.api.Test;

import com.interviewcopilot.common.error.BusinessException;
import com.interviewcopilot.common.error.ErrorCode;

/**
 * UT-SET-001：白名单/类型/范围校验（逐键合法与非法值）。
 */
class SettingValidatorTest {

    private final SettingValidator validator = new SettingValidator();

    @Test
    void defaultsCoverTwelveKeys() {
        assertThat(SettingKeys.DEFAULTS).hasSize(12);
        assertThat(SettingKeys.DEFAULTS.get(SettingKeys.UI_SHORTCUT_TOGGLE_FLOATING))
                .isEqualTo("CommandOrControl+Shift+Space");
        assertThat(SettingKeys.DEFAULTS.get(SettingKeys.PRIVACY_LOG_PROMPT_CONTENT)).isEqualTo("false");
        assertThat(SettingKeys.DEFAULTS.get(SettingKeys.UI_FLOATING_OPACITY)).isEqualTo("0.92");
        assertThat(SettingKeys.DEFAULTS.get(SettingKeys.CHAT_CONTEXT_MESSAGE_LIMIT)).isEqualTo("20");
    }

    @Test
    void themeAcceptsOnlyThreeValues() {
        assertThat(validator.validate(SettingKeys.APP_THEME, "system")).isNull();
        assertThat(validator.validate(SettingKeys.APP_THEME, "light")).isNull();
        assertThat(validator.validate(SettingKeys.APP_THEME, "dark")).isNull();
        assertThat(validator.validate(SettingKeys.APP_THEME, "DARK")).isNull();
        assertThat(validator.validate(SettingKeys.APP_THEME, "blue")).isNotNull();
        assertThat(validator.validate(SettingKeys.APP_THEME, "")).isNotNull();
    }

    @Test
    void languageIsFixedToZhCn() {
        assertThat(validator.validate(SettingKeys.APP_LANGUAGE, "zh-CN")).isNull();
        assertThat(validator.validate(SettingKeys.APP_LANGUAGE, "en-US")).isNotNull();
    }

    @Test
    void contextMessageLimitRangeIsOneToHundred() {
        assertThat(validator.validate(SettingKeys.CHAT_CONTEXT_MESSAGE_LIMIT, "1")).isNull();
        assertThat(validator.validate(SettingKeys.CHAT_CONTEXT_MESSAGE_LIMIT, "20")).isNull();
        assertThat(validator.validate(SettingKeys.CHAT_CONTEXT_MESSAGE_LIMIT, "100")).isNull();
        assertThat(validator.validate(SettingKeys.CHAT_CONTEXT_MESSAGE_LIMIT, "0")).isNotNull();
        assertThat(validator.validate(SettingKeys.CHAT_CONTEXT_MESSAGE_LIMIT, "101")).isNotNull();
        assertThat(validator.validate(SettingKeys.CHAT_CONTEXT_MESSAGE_LIMIT, "abc")).isNotNull();
    }

    @Test
    void opacityRangeIsZeroPointSixToOne() {
        assertThat(validator.validate(SettingKeys.UI_FLOATING_OPACITY, "0.6")).isNull();
        assertThat(validator.validate(SettingKeys.UI_FLOATING_OPACITY, "0.92")).isNull();
        assertThat(validator.validate(SettingKeys.UI_FLOATING_OPACITY, "1.0")).isNull();
        assertThat(validator.validate(SettingKeys.UI_FLOATING_OPACITY, "0.5")).isNotNull();
        assertThat(validator.validate(SettingKeys.UI_FLOATING_OPACITY, "1.1")).isNotNull();
        assertThat(validator.validate(SettingKeys.UI_FLOATING_OPACITY, "high")).isNotNull();
    }

    @Test
    void booleanKeysAcceptTrueOrFalseOnly() {
        for (String key : new String[] {
                SettingKeys.CHAT_AUTO_TITLE, SettingKeys.UI_FLOATING_ALWAYS_ON_TOP,
                SettingKeys.PRIVACY_LOG_PROMPT_CONTENT, SettingKeys.TRAY_ENABLED}) {
            assertThat(validator.validate(key, "true")).isNull();
            assertThat(validator.validate(key, "false")).isNull();
            assertThat(validator.validate(key, "True")).isNull();
            assertThat(validator.validate(key, "1")).isNotNull();
            assertThat(validator.validate(key, "yes")).isNotNull();
        }
    }

    @Test
    void providerIdAllowsEmptyOrPositiveInteger() {
        assertThat(validator.validate(SettingKeys.AI_DEFAULT_PROVIDER_ID, "")).isNull();
        assertThat(validator.validate(SettingKeys.AI_DEFAULT_PROVIDER_ID, "2")).isNull();
        assertThat(validator.validate(SettingKeys.AI_DEFAULT_PROVIDER_ID, "0")).isNotNull();
        assertThat(validator.validate(SettingKeys.AI_DEFAULT_PROVIDER_ID, "-1")).isNotNull();
        assertThat(validator.validate(SettingKeys.AI_DEFAULT_PROVIDER_ID, "abc")).isNotNull();
    }

    @Test
    void modelKeyAllowsEmptyOrAnyNonEmpty() {
        assertThat(validator.validate(SettingKeys.AI_DEFAULT_MODEL_KEY, "")).isNull();
        assertThat(validator.validate(SettingKeys.AI_DEFAULT_MODEL_KEY, "deepseek-chat")).isNull();
    }

    @Test
    void acceleratorMustLookLikeElectronAccelerator() {
        assertThat(validator.validate(SettingKeys.UI_SHORTCUT_TOGGLE_FLOATING,
                "CommandOrControl+Shift+Space")).isNull();
        assertThat(validator.validate(SettingKeys.UI_SHORTCUT_QUICK_SEND,
                "CommandOrControl+Shift+Enter")).isNull();
        assertThat(validator.validate(SettingKeys.UI_SHORTCUT_TOGGLE_FLOATING, "")).isNotNull();
        assertThat(validator.validate(SettingKeys.UI_SHORTCUT_TOGGLE_FLOATING, "Space")).isNotNull();
        assertThat(validator.validate(SettingKeys.UI_SHORTCUT_TOGGLE_FLOATING,
                "CommandOrControl++Space")).isNotNull();
    }

    @Test
    void unknownKeyRejected() {
        assertThat(validator.validate("app.unknown", "x")).isNotNull();
        assertThat(validator.validate(null, "x")).isNotNull();
    }

    @Test
    void nullValueRejected() {
        assertThat(validator.validate(SettingKeys.APP_THEME, null)).isNotNull();
    }

    @Test
    void validateAllCollectsEveryError() {
        Map<String, String> items = new LinkedHashMap<>();
        items.put(SettingKeys.APP_THEME, "blue");
        items.put(SettingKeys.UI_FLOATING_OPACITY, "0.5");
        items.put(SettingKeys.CHAT_CONTEXT_MESSAGE_LIMIT, "0");

        assertThatThrownBy(() -> validator.validateAll(items))
                .isInstanceOf(BusinessException.class)
                .satisfies(error -> {
                    BusinessException business = (BusinessException) error;
                    assertThat(business.code()).isEqualTo(ErrorCode.COMMON_VALIDATION_FAILED);
                    assertThat(String.valueOf(business.details()))
                            .contains("app.theme")
                            .contains("ui.floating.opacity")
                            .contains("chat.contextMessageLimit");
                });
    }

    @Test
    void emptyItemsRejected() {
        assertThatThrownBy(() -> validator.validateAll(Map.of()))
                .isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> validator.validateAll(null))
                .isInstanceOf(BusinessException.class);
    }
}
