<script setup lang="ts">
import { onBeforeUnmount, onMounted, ref } from 'vue'
import { ElMessage } from 'element-plus'

import type { ShortcutAction, ShortcutItem } from '@interview-copilot/shared'

import {
  RECORDING_HINT,
  SHORTCUT_DEFAULT_VALUES,
  SHORTCUT_LABELS,
  SHORTCUT_SETTING_KEYS,
  formatAccelerator,
  toAccelerator,
} from '../../services/shortcut-recorder'
import { validateAccelerator } from '@interview-copilot/shared'
import { useSettingsStore } from '../../stores/settings'

/**
 * 快捷键设置分区（TASK-046）。
 *
 * 数据流：
 * 1. 挂载时 `icp:shortcut:list` 读取**实际注册状态**（可能与设置不同，例如冲突导致回退）；
 * 2. 录制新组合键 → 本地校验 → `icp:shortcut:update` 重新注册；
 * 3. 注册成功才 `PUT /settings` 持久化（失败不写库，避免"设置了但没生效"）；
 * 4. 冲突时提示被占用并回滚显示。
 */
const settings = useSettingsStore()

const items = ref<ShortcutItem[]>([])
const recording = ref<ShortcutAction | null>(null)
const conflicts = ref<Record<string, string>>({})
const busy = ref(false)

const ACTIONS: ShortcutAction[] = ['toggle_floating', 'quick_send']

onMounted(() => {
  void refresh()
  window.addEventListener('keydown', onRecordingKeydown, true)
})

onBeforeUnmount(() => {
  window.removeEventListener('keydown', onRecordingKeydown, true)
})

async function refresh(): Promise<void> {
  try {
    const result = await window.icp?.shortcut?.list?.()
    items.value = result?.items ?? []
  } catch {
    items.value = []
  }
}

function itemOf(action: ShortcutAction): ShortcutItem | undefined {
  return items.value.find((item) => item.action === action)
}

/** 显示值：优先用**实际注册**的 accelerator，回退到设置值。 */
function displayOf(action: ShortcutAction): string {
  const registered = itemOf(action)?.accelerator
  if (registered) {
    return formatAccelerator(registered)
  }
  return formatAccelerator(settings.get(SHORTCUT_SETTING_KEYS[action]))
}

function startRecording(action: ShortcutAction): void {
  recording.value = action
  conflicts.value = { ...conflicts.value, [action]: '' }
}

function cancelRecording(): void {
  recording.value = null
}

async function onRecordingKeydown(event: KeyboardEvent): Promise<void> {
  const action = recording.value
  if (!action) {
    return
  }
  // 录制态吞掉所有按键，避免触发页面其它快捷键
  event.preventDefault()
  event.stopPropagation()

  if (event.key === 'Escape') {
    cancelRecording()
    return
  }

  const accelerator = toAccelerator({
    key: event.key,
    ctrlKey: event.ctrlKey,
    shiftKey: event.shiftKey,
    altKey: event.altKey,
    metaKey: event.metaKey,
  })
  // 只按下修饰键：等待主键
  if (!accelerator) {
    return
  }

  recording.value = null
  await applyShortcut(action, accelerator)
}

/** 校验 → 注册 → 持久化。任一步失败都不写设置。 */
async function applyShortcut(action: ShortcutAction, accelerator: string): Promise<void> {
  const check = validateAccelerator(accelerator)
  if (!check.valid) {
    ElMessage.warning(check.reason ?? '快捷键格式非法')
    conflicts.value = { ...conflicts.value, [action]: check.reason ?? '' }
    return
  }

  busy.value = true
  try {
    const outcome = (await window.icp?.shortcut?.update?.({ action, accelerator })) as
      | { ok: boolean; conflict?: string; message?: string }
      | undefined

    if (!outcome?.ok) {
      const conflictText =
        outcome?.conflict != null
          ? `被其他程序占用：${formatAccelerator(outcome.conflict)}`
          : (outcome?.message ?? '快捷键注册失败')
      conflicts.value = { ...conflicts.value, [action]: conflictText }
      ElMessage.error(conflictText)
      // 回滚显示：重新读取实际状态（主进程已自动恢复原快捷键）
      await refresh()
      return
    }

    conflicts.value = { ...conflicts.value, [action]: '' }
    settings.set(SHORTCUT_SETTING_KEYS[action], accelerator)
    await settings.save()
    await refresh()
    ElMessage.success('快捷键已更新')
  } finally {
    busy.value = false
  }
}

async function restoreDefault(action: ShortcutAction): Promise<void> {
  await applyShortcut(action, SHORTCUT_DEFAULT_VALUES[action])
}
</script>

<template>
  <section class="shortcut-settings">
    <div
      v-for="action in ACTIONS"
      :key="action"
      class="shortcut-row"
      :data-action="action"
      :data-recording="recording === action ? 'true' : 'false'"
    >
      <label class="shortcut-row__label">{{ SHORTCUT_LABELS[action] }}</label>

      <div class="shortcut-row__value">
        <el-tag v-if="recording === action" size="small" type="warning">录制中</el-tag>
        <kbd v-else class="shortcut-row__keys">{{ displayOf(action) }}</kbd>

        <el-tag
          v-if="!recording && !itemOf(action)?.registered"
          size="small"
          type="warning"
          class="shortcut-row__warn"
        >
          未生效
        </el-tag>
      </div>

      <div class="shortcut-row__actions">
        <el-button
          v-if="recording === action"
          size="small"
          :disabled="busy"
          @click="cancelRecording"
        >
          取消
        </el-button>
        <el-button v-else size="small" :disabled="busy" @click="startRecording(action)">
          修改
        </el-button>
        <el-button size="small" link :disabled="busy" @click="restoreDefault(action)">
          恢复默认
        </el-button>
      </div>

      <p v-if="recording === action" class="shortcut-row__hint">{{ RECORDING_HINT }}</p>
      <p v-else-if="conflicts[action]" class="shortcut-row__error">{{ conflicts[action] }}</p>
      <p v-else-if="itemOf(action) && !itemOf(action)?.registered" class="shortcut-row__error">
        该快捷键未生效，可能被系统或其他程序占用，请修改为其它组合键。
      </p>
    </div>

    <p class="shortcut-settings__note">
      快捷键仅在应用运行时有效；关闭应用后组合键会恢复系统默认行为。
    </p>
  </section>
</template>

<style scoped>
.shortcut-settings {
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.shortcut-row {
  display: grid;
  grid-template-columns: 160px 1fr auto;
  align-items: center;
  gap: 10px;
  row-gap: 4px;
}

.shortcut-row__label {
  font-size: 13px;
}

.shortcut-row__value {
  display: flex;
  align-items: center;
  gap: 8px;
}

.shortcut-row__keys {
  font-family: ui-monospace, SFMono-Regular, Consolas, monospace;
  font-size: 12px;
  padding: 2px 8px;
  border: 1px solid var(--icp-border);
  border-radius: 4px;
  background: var(--icp-bg-muted);
}

.shortcut-row__actions {
  display: flex;
  align-items: center;
  gap: 6px;
}

.shortcut-row__hint {
  grid-column: 2 / -1;
  font-size: 11px;
  color: var(--icp-text-muted);
  margin: 0;
}

.shortcut-row__error {
  grid-column: 2 / -1;
  font-size: 11px;
  color: var(--el-color-danger);
  margin: 0;
}

.shortcut-settings__note {
  font-size: 11px;
  color: var(--icp-text-muted);
  margin: 0;
}
</style>
