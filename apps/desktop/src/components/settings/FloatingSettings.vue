<script setup lang="ts">
import { ElMessage } from 'element-plus'

import { SETTING_LIMITS, useSettingsStore } from '../../stores/settings'

/**
 * 悬浮窗设置（TASK-050）。
 *
 * - 不透明度滑块：调整时**立即**调用 `icp:window:set-opacity`（实时预览），松手后随设置保存；
 * - 始终置顶：立即调用 `icp:window:set-always-on-top`；
 * - 均从设置读取初值，保存失败时由设置页统一回滚提示。
 */
const settings = useSettingsStore()

const opacity = computed({
  get: () => settings.getNumber('ui.floating.opacity'),
  set: (value: number) => {
    // 越界 clamp，与主进程行为一致（避免滑块异常值）
    const clamped = Math.min(
      SETTING_LIMITS.opacityMax,
      Math.max(SETTING_LIMITS.opacityMin, Number(value.toFixed(2))),
    )
    settings.set('ui.floating.opacity', String(clamped))
    void applyOpacity(clamped)
  },
})

const alwaysOnTop = computed({
  get: () => settings.getBoolean('ui.floating.alwaysOnTop'),
  set: (value: boolean) => {
    settings.set('ui.floating.alwaysOnTop', String(value))
    void applyAlwaysOnTop(value)
  },
})

async function applyOpacity(value: number): Promise<void> {
  try {
    await window.icp?.window?.setOpacity?.({ opacity: value })
  } catch {
    ElMessage.warning('悬浮窗不透明度预览失败（悬浮窗可能尚未打开）')
  }
}

async function applyAlwaysOnTop(value: boolean): Promise<void> {
  try {
    await window.icp?.window?.setAlwaysOnTop?.({ enabled: value })
  } catch {
    ElMessage.warning('置顶设置预览失败（悬浮窗可能尚未打开）')
  }
}
</script>

<template>
  <section class="floating-settings">
    <div class="settings-row">
      <label class="settings-row__label">不透明度</label>
      <el-slider
        v-model="opacity"
        :min="SETTING_LIMITS.opacityMin"
        :max="SETTING_LIMITS.opacityMax"
        :step="0.02"
        class="floating-settings__slider"
      />
      <span class="settings-row__hint">{{ opacity.toFixed(2) }}（调整后悬浮窗立即变化）</span>
    </div>

    <div class="settings-row">
      <label class="settings-row__label">始终置顶</label>
      <el-switch v-model="alwaysOnTop" />
      <span class="settings-row__hint">仅作用于悬浮窗；主窗口不受影响</span>
    </div>
  </section>
</template>

<style scoped>
.floating-settings {
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.floating-settings__slider {
  width: 220px;
}
</style>
