import { defineStore } from 'pinia'
import { ref } from 'vue'

/**
 * 设置 store（TASK-010 骨架）。
 *
 * 键名与基线 §6.2 的 `app_setting` 对齐；TASK-025 会接入后端读写，
 * 当前仅提供内存态与默认值。
 */
export const DEFAULT_SETTINGS = {
  'app.theme': 'system',
  'app.language': 'zh-CN',
  'ui.floating.opacity': 0.92,
  'ui.floating.alwaysOnTop': true,
  'ui.shortcut.toggleFloating': 'CommandOrControl+Shift+Space',
  'ui.shortcut.quickSend': 'CommandOrControl+Shift+Enter',
  'privacy.logPromptContent': false,
  'tray.enabled': true,
} as const

export type SettingKey = keyof typeof DEFAULT_SETTINGS

export const useSettingsStore = defineStore('settings', () => {
  const values = ref<Record<string, unknown>>({ ...DEFAULT_SETTINGS })
  const loaded = ref(false)

  function get<T = unknown>(key: SettingKey): T {
    return values.value[key] as T
  }

  function set(key: string, value: unknown): void {
    values.value = { ...values.value, [key]: value }
  }

  /** 预留给 TASK-025：从后端 GET /settings 载入。 */
  async function load(): Promise<void> {
    loaded.value = true
  }

  return { values, loaded, get, set, load }
})
