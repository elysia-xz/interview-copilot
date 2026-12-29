<script setup lang="ts">
import { ElMessage } from 'element-plus'
import { computed, ref } from 'vue'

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

/**
 * TASK-092 技术验证：点击穿透开关（不持久化）。
 * 开启后悬浮窗不再接收鼠标事件；用户需回到此设置页关闭以恢复（主窗口不受影响）。
 */
const ignoreMouseEvents = ref(false)
const ignorePending = ref(false)

async function onIgnoreMouseEvents(value: boolean | string | number | undefined): Promise<void> {
  const next = value === true
  ignorePending.value = true
  try {
    const result = await window.icp?.window?.setIgnoreMouseEvents?.({ ignore: next })
    if (result && result.ok === false) {
      ElMessage.warning('点击穿透设置被拒绝（参数无效）')
      return
    }
    ignoreMouseEvents.value = next
    if (result && result.applied === false) {
      ElMessage.info('悬浮窗尚未打开：点击穿透将在悬浮窗创建时生效')
    }
  } catch {
    ElMessage.warning('点击穿透设置失败（悬浮窗可能尚未打开）')
  } finally {
    ignorePending.value = false
  }
}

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

    <div class="settings-row" data-testid="floating-ignore-mouse-row">
      <label class="settings-row__label">点击穿透（技术验证）</label>
      <el-switch
        :model-value="ignoreMouseEvents"
        :loading="ignorePending"
        data-testid="floating-ignore-mouse-switch"
        @update:model-value="onIgnoreMouseEvents"
      />
      <span class="settings-row__hint">
        开启后鼠标点击会穿过悬浮窗（只影响悬浮窗，不持久化）。请回到本设置关闭以恢复鼠标交互；
        开启前也可用托盘「显示主窗口」返回。
      </span>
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
