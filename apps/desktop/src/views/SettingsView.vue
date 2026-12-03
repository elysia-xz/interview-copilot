<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { ElMessage } from 'element-plus'
import ErrorNotice from '../components/common/ErrorNotice.vue'
import ShortcutSettings from '../components/settings/ShortcutSettings.vue'
import { createThemeController } from '../composables/useThemeController'
import { normalizeThemePreference, type ThemePreference } from '../services/theme'
import { present, type PresentedError } from '../composables/useErrorHandler'
import { useSettingsStore, SETTING_LIMITS } from '../stores/settings'
import type { AppInfo } from '@interview-copilot/shared'

/**
 * 设置页（TASK-037）。
 *
 * 分区：通用 / 对话 / 隐私 / 悬浮窗 / 快捷键（占位）/ 关于。
 * 保存时只提交变更键；失败回滚并展示统一错误。
 */
const settings = useSettingsStore()
const theme = createThemeController()
const appInfo = ref<AppInfo | null>(null)
const saveError = ref<PresentedError | null>(null)

/** 对话上下文条数（数字输入用局部变量避免字符串抖动）。 */
const contextLimit = computed({
  get: () => settings.getNumber('chat.contextMessageLimit'),
  set: (value: number) => settings.set('chat.contextMessageLimit', String(value)),
})

const opacity = computed({
  get: () => settings.getNumber('ui.floating.opacity'),
  set: (value: number) => settings.set('ui.floating.opacity', String(value)),
})

/** 主题切换：立即生效并持久化；失败回滚并提示（TASK-048）。 */
async function onThemeChange(value: string | number | boolean | undefined): Promise<void> {
  const next: ThemePreference = normalizeThemePreference(String(value ?? ''))
  const ok = await theme.setTheme(next)
  if (!ok) {
    ElMessage.error('主题保存失败，已恢复为原主题')
  }
}

onMounted(async () => {
  try {
    await settings.load()
  } catch {
    ElMessage.warning('无法读取设置，当前显示默认值')
  }
  try {
    appInfo.value = (await window.icp?.app.getInfo?.()) ?? null
  } catch {
    appInfo.value = null
  }
})

async function onSave(): Promise<void> {
  saveError.value = null
  try {
    await settings.save()
    ElMessage.success('设置已保存')
  } catch (error) {
    saveError.value = present(error, 'banner')
  }
}

function onRevert(): void {
  settings.revert()
  saveError.value = null
}

function onRetry(): void {
  void onSave()
}
</script>

<template>
  <section class="settings-page">
    <header class="settings-page__header">
      <h2>设置</h2>
      <span class="settings-page__hint">修改后点击「保存」生效</span>
      <div class="settings-page__spacer" />
      <el-button size="small" :disabled="!settings.isDirty || settings.saving" @click="onRevert">
        还原
      </el-button>
      <el-button
        size="small"
        type="primary"
        :loading="settings.saving"
        :disabled="!settings.isDirty"
        @click="onSave"
      >
        保存
      </el-button>
    </header>

    <ErrorNotice v-if="saveError" class="settings-page__error" :error="saveError" @retry="onRetry" @close="saveError = null" />

    <div v-if="settings.loading" class="settings-page__loading">
      <el-skeleton :rows="6" animated />
    </div>

    <template v-else>
      <!-- 通用 -->
      <section class="settings-group">
        <h3>通用</h3>
        <div class="settings-row">
          <label class="settings-row__label">主题</label>
          <el-radio-group :model-value="theme.preference.value" @update:model-value="onThemeChange">
            <el-radio-button value="system">跟随系统</el-radio-button>
            <el-radio-button value="light">浅色</el-radio-button>
            <el-radio-button value="dark">深色</el-radio-button>
          </el-radio-group>
          <span class="settings-row__hint">
            立即生效并保存；「跟随系统」时系统切换深浅色会自动跟随（当前：{{ theme.resolved.value === 'dark' ? '深色' : '浅色' }}）
          </span>
        </div>
        <div class="settings-row">
          <label class="settings-row__label">语言</label>
          <el-input model-value="zh-CN（简体中文）" disabled class="settings-row__control" />
          <span class="settings-row__hint">V0.1 仅支持简体中文</span>
        </div>
      </section>

      <!-- 对话 -->
      <section class="settings-group">
        <h3>对话</h3>
        <div class="settings-row">
          <label class="settings-row__label">上下文消息条数</label>
          <el-input-number
            v-model="contextLimit"
            :min="SETTING_LIMITS.contextMessageLimitMin"
            :max="SETTING_LIMITS.contextMessageLimitMax"
            :step="1"
            size="small"
          />
          <span class="settings-row__hint">
            携带最近 {{ contextLimit }} 条已完成消息（{{ SETTING_LIMITS.contextMessageLimitMin }}–{{
              SETTING_LIMITS.contextMessageLimitMax
            }}）
          </span>
        </div>
        <div class="settings-row">
          <label class="settings-row__label">自动生成标题</label>
          <el-switch
            :model-value="settings.getBoolean('chat.autoTitle')"
            @update:model-value="(value: string | number | boolean | undefined) => settings.set('chat.autoTitle', String(value))"
          />
          <span class="settings-row__hint">开启后按首个问题前 30 字生成会话标题</span>
        </div>
      </section>

      <!-- 隐私 -->
      <section class="settings-group">
        <h3>隐私</h3>
        <div class="settings-row settings-row--stack">
          <label class="settings-row__label">在日志中记录提示词内容</label>
          <el-switch
            :model-value="settings.getBoolean('privacy.logPromptContent')"
            @update:model-value="(value: string | number | boolean | undefined) => settings.set('privacy.logPromptContent', String(value))"
          />
          <p class="settings-row__warning">
            默认关闭。开启后，日志文件可能包含你的提问与上下文内容，**可能泄露面试题目或个人信息**；
            仅在排查问题时临时开启，排查后请关闭。回答内容与 API Key 始终不会写入日志。
          </p>
        </div>
      </section>

      <!-- 悬浮窗 -->
      <section class="settings-group">
        <h3>悬浮窗</h3>
        <div class="settings-row">
          <label class="settings-row__label">不透明度</label>
          <el-slider
            v-model="opacity"
            :min="SETTING_LIMITS.opacityMin"
            :max="SETTING_LIMITS.opacityMax"
            :step="0.02"
            class="settings-row__slider"
          />
          <span class="settings-row__hint">{{ opacity.toFixed(2) }}</span>
        </div>
        <div class="settings-row">
          <label class="settings-row__label">窗口置顶</label>
          <el-switch
            :model-value="settings.getBoolean('ui.floating.alwaysOnTop')"
            @update:model-value="(value: string | number | boolean | undefined) => settings.set('ui.floating.alwaysOnTop', String(value))"
          />
          <span class="settings-row__hint">悬浮窗窗口能力在 Sprint 3 接入</span>
        </div>
      </section>

      <!-- 快捷键 -->
      <section class="settings-group">
        <h3>快捷键</h3>
        <ShortcutSettings />
      </section>

      <!-- 关于 -->
      <section class="settings-group">
        <h3>关于</h3>
        <div class="settings-row">
          <label class="settings-row__label">版本</label>
          <span class="settings-row__value">{{ appInfo?.version ?? '0.1.0' }}</span>
        </div>
        <div class="settings-row">
          <label class="settings-row__label">数据目录</label>
          <span class="settings-row__value settings-row__value--path">
            {{ appInfo?.dataDir ?? '（主进程信息不可用）' }}
          </span>
        </div>
        <p class="settings-row__hint">打开目录与日志入口在 TASK-050 接入</p>
      </section>
    </template>
  </section>
</template>

<style scoped>
.settings-page {
  display: flex;
  flex-direction: column;
  height: 100%;
  min-height: 0;
  padding: 12px 20px 24px;
  overflow-y: auto;
}

.settings-page__header {
  display: flex;
  align-items: baseline;
  gap: 12px;
  margin-bottom: 8px;
}

.settings-page__header h2 {
  font-size: 16px;
}

.settings-page__hint {
  font-size: 12px;
  color: var(--icp-text-muted);
}

.settings-page__spacer {
  flex: 1;
}

.settings-page__error {
  margin: 8px 0;
}

.settings-page__loading {
  margin-top: 12px;
}

.settings-group {
  margin-top: 18px;
  padding-top: 12px;
  border-top: 1px solid var(--icp-border);
}

.settings-group h3 {
  font-size: 13px;
  font-weight: 600;
  margin-bottom: 10px;
}

.settings-row {
  display: flex;
  align-items: center;
  gap: 12px;
  margin-bottom: 12px;
}

.settings-row--stack {
  flex-wrap: wrap;
}

.settings-row__label {
  flex: 0 0 140px;
  font-size: 13px;
  color: var(--icp-text);
}

.settings-row__hint {
  font-size: 11px;
  color: var(--icp-text-muted);
}

.settings-row__warning {
  flex: 1 1 100%;
  margin: 4px 0 0;
  padding: 6px 10px;
  font-size: 11px;
  line-height: 1.6;
  color: var(--el-color-warning);
  background: var(--el-color-warning-light-9);
  border-radius: 6px;
}

.settings-row__value {
  font-size: 12px;
  color: var(--icp-text-muted);
}

.settings-row__value--path {
  font-family: ui-monospace, monospace;
  word-break: break-all;
}

.settings-row__slider {
  width: 220px;
}

.settings-row__control {
  width: 220px;
}
</style>
