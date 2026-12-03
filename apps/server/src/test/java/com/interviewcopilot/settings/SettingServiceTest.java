package com.interviewcopilot.settings;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.interviewcopilot.common.error.BusinessException;
import com.interviewcopilot.common.error.ErrorCode;

/**
 * UT-SET-002 / IT-SET-001：部分更新合并语义、契约、持久化与 updated_at。
 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class SettingServiceTest {

    private static final String TOKEN = "test-local-token-0123456789abcdef";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private SettingService settingService;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private ObjectMapper objectMapper;

    // ---- 读取 ----

    @Test
    void getReturnsTwelveSeedKeys() throws Exception {
        mockMvc.perform(get("/settings").header("X-ICP-Token", TOKEN))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(12))
                .andExpect(jsonPath("$.data['app.theme']").value("system"))
                .andExpect(jsonPath("$.data['app.language']").value("zh-CN"))
                .andExpect(jsonPath("$.data['chat.contextMessageLimit']").value("20"))
                .andExpect(jsonPath("$.data['ui.floating.opacity']").value("0.92"))
                .andExpect(jsonPath("$.data['ui.shortcut.toggleFloating']")
                        .value("CommandOrControl+Shift+Space"))
                .andExpect(jsonPath("$.data['ui.shortcut.quickSend']")
                        .value("CommandOrControl+Shift+Enter"))
                .andExpect(jsonPath("$.data['privacy.logPromptContent']").value("false"))
                .andExpect(jsonPath("$.data['tray.enabled']").value("true"));
    }

    @Test
    void missingRowFallsBackToDefaultWithoutWriting() {
        jdbc.update("DELETE FROM app_setting WHERE setting_key = ?", SettingKeys.APP_THEME);

        assertThat(settingService.getAll().get(SettingKeys.APP_THEME)).isEqualTo("system");
        Integer count = jdbc.queryForObject(
                "SELECT COUNT(*) FROM app_setting WHERE setting_key = ?", Integer.class, SettingKeys.APP_THEME);
        assertThat(count).as("读取回退不应写库").isZero();
    }

    @Test
    void privacyDefaultIsFalse() {
        assertThat(settingService.getAll().get(SettingKeys.PRIVACY_LOG_PROMPT_CONTENT)).isEqualTo("false");
    }

    // ---- 部分更新 ----

    @Test
    void partialUpdateOnlyTouchesGivenKeys() throws Exception {
        String body = objectMapper.writeValueAsString(Map.of("items", Map.of(
                SettingKeys.APP_THEME, "dark",
                SettingKeys.CHAT_CONTEXT_MESSAGE_LIMIT, "30")));

        mockMvc.perform(put("/settings").header("X-ICP-Token", TOKEN)
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data['app.theme']").value("dark"))
                .andExpect(jsonPath("$.data['chat.contextMessageLimit']").value("30"))
                // 未传的键保持不变
                .andExpect(jsonPath("$.data['ui.floating.opacity']").value("0.92"))
                .andExpect(jsonPath("$.data['app.language']").value("zh-CN"));
    }

    @Test
    void updatePersistsAndBumpsUpdatedAt() {
        String before = jdbc.queryForObject(
                "SELECT updated_at FROM app_setting WHERE setting_key = ?", String.class, SettingKeys.APP_THEME);

        settingService.update(Map.of(SettingKeys.APP_THEME, "light"));

        assertThat(settingService.get(SettingKeys.APP_THEME)).isEqualTo("light");
        String after = jdbc.queryForObject(
                "SELECT updated_at FROM app_setting WHERE setting_key = ?", String.class, SettingKeys.APP_THEME);
        assertThat(after).isNotBlank();
        assertThat(after.compareTo(before)).isGreaterThanOrEqualTo(0);
    }

    @Test
    void booleanIsStoredAsLowercaseString() {
        settingService.update(Map.of(SettingKeys.TRAY_ENABLED, "False"));
        assertThat(settingService.get(SettingKeys.TRAY_ENABLED)).isEqualTo("false");
    }

    @Test
    void updatesAreIdempotent() {
        settingService.update(Map.of(SettingKeys.UI_FLOATING_OPACITY, "0.8"));
        settingService.update(Map.of(SettingKeys.UI_FLOATING_OPACITY, "0.8"));

        assertThat(settingService.get(SettingKeys.UI_FLOATING_OPACITY)).isEqualTo("0.8");
        Integer count = jdbc.queryForObject(
                "SELECT COUNT(*) FROM app_setting WHERE setting_key = ?", Integer.class,
                SettingKeys.UI_FLOATING_OPACITY);
        assertThat(count).isEqualTo(1);
    }

    // ---- 校验 ----

    @Test
    void invalidValuesRejectedWithFieldDetails() throws Exception {
        String body = objectMapper.writeValueAsString(Map.of("items", Map.of(
                SettingKeys.UI_FLOATING_OPACITY, "0.5")));

        mockMvc.perform(put("/settings").header("X-ICP-Token", TOKEN)
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("COMMON_VALIDATION_FAILED"))
                .andExpect(jsonPath("$.error.details.fields[0].field").value("ui.floating.opacity"))
                .andExpect(jsonPath("$.error.details.fields[0].message").isNotEmpty());
    }

    @Test
    void unknownKeyRejectedAndNothingWritten() {
        Map<String, String> before = settingService.getAll();

        assertThatThrownBy(() -> settingService.update(Map.of(
                SettingKeys.APP_THEME, "dark", "app.bogus", "x")))
                .isInstanceOf(BusinessException.class)
                .satisfies(error -> assertThat(((BusinessException) error).code())
                        .isEqualTo(ErrorCode.COMMON_VALIDATION_FAILED));

        // 整批失败：合法键也不应写入
        assertThat(settingService.getAll()).isEqualTo(before);
    }

    @Test
    void languageOtherThanZhCnRejected() throws Exception {
        String body = objectMapper.writeValueAsString(Map.of("items", Map.of(
                SettingKeys.APP_LANGUAGE, "en-US")));

        mockMvc.perform(put("/settings").header("X-ICP-Token", TOKEN)
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isBadRequest());
    }

    @Test
    void contextLimitOutOfRangeRejectedForBothBounds() throws Exception {
        for (String invalid : new String[] {"0", "101"}) {
            String body = objectMapper.writeValueAsString(Map.of("items", Map.of(
                    SettingKeys.CHAT_CONTEXT_MESSAGE_LIMIT, invalid)));
            mockMvc.perform(put("/settings").header("X-ICP-Token", TOKEN)
                            .contentType(MediaType.APPLICATION_JSON).content(body))
                    .andExpect(status().isBadRequest());
        }
    }

    @Test
    void emptyItemsRejected() throws Exception {
        mockMvc.perform(put("/settings").header("X-ICP-Token", TOKEN)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"items\":{}}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void settingsRequireToken() throws Exception {
        mockMvc.perform(get("/settings")).andExpect(status().isUnauthorized());
        mockMvc.perform(put("/settings").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"items\":{\"app.theme\":\"dark\"}}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void updateResponseIsFullMap() throws Exception {
        String body = objectMapper.writeValueAsString(Map.of("items", Map.of(
                SettingKeys.APP_THEME, "dark")));

        String response = mockMvc.perform(put("/settings").header("X-ICP-Token", TOKEN)
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);

        assertThat(objectMapper.readTree(response).path("data").size()).isEqualTo(12);
    }
}
