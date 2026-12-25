import { defineStore } from 'pinia'
import { computed, ref } from 'vue'
import { get as httpGet, put } from '../services/http'
import { ApiError } from '../services/http'

/**
 * 设置 store（TASK-010 骨架；TASK-037 接入后端读写）。
 *
 * 值统一以**字符串**存储（与 `GET /settings` 契约一致），
 * 由 UI 层按需转换（布尔用 `'true'`/`'false'`，数值用字符串）。
 *
 * 特性：
 * - 加载全量设置并保留一份 `saved` 快照；
 * - 编辑只改 `values`，`dirtyKeys` 计算真正变更的键；
 * - 保存只提交变更键；失败时**回滚**到保存前的值。
 */

/**
 * 设置项默认值（**带类型**，供 UI 逻辑与既有契约使用）。
 *
 * 注意：`GET /settings` 返回的是**字符串**映射，见 {@link SETTING_DEFAULTS}。
 * 两者必须同源更新，避免"界面显示 0.92、请求发送 '0.9'"这类漂移。
 */
export const DEFAULT_SETTINGS = {
  'app.theme': 'system',
  'app.language': 'zh-CN',
  'ui.floating.opacity': 0.92,
  'ui.floating.alwaysOnTop': true,
  'ui.shortcut.toggleFloating': 'CommandOrControl+Shift+Space',
  'ui.shortcut.quickSend': 'CommandOrControl+Shift+Enter',
  'privacy.logPromptContent': false,
  'privacy.voiceInputEnabled': false,
  'tray.enabled': true,
} as const

/**
 * 后端 `app_setting` 的 12 个字符串默认值（与 Flyway V2 种子逐字一致）。
 *
 * store 内部统一用字符串，以便与 API 契约一一对应。
 */
export const SETTING_DEFAULTS: Record<string, string> = {
  'app.theme': 'system',
  'app.language': 'zh-CN',
  'ai.defaultProviderId': '',
  'ai.defaultModelKey': '',
  'chat.contextMessageLimit': '20',
  'chat.autoTitle': 'true',
  'ui.floating.opacity': '0.92',
  'ui.floating.alwaysOnTop': 'true',
  'ui.shortcut.toggleFloating': 'CommandOrControl+Shift+Space',
  'ui.shortcut.quickSend': 'CommandOrControl+Shift+Enter',
  'privacy.logPromptContent': 'false',
  'privacy.voiceInputEnabled': 'false',
  'tray.enabled': 'true',
}

export type SettingKey = keyof typeof DEFAULT_SETTINGS

/** 前端校验（与 TASK-025 后端规则保持一致，先本地拦一层）。 */
export interface SettingValidationError {
  field: string
  message: string
}

export const SETTING_LIMITS = {
  contextMessageLimitMin: 1,
  contextMessageLimitMax: 100,
  opacityMin: 0.6,
  opacityMax: 1.0,
} as const

export function validateSetting(key: string, value: string): SettingValidationError | null {
  switch (key) {
    case 'app.theme': {
      const normalized = value.toLowerCase()
      if (!['system', 'light', 'dark'].includes(normalized)) {
        return { field: key, message: '主题只能是 system、light 或 dark' }
      }
      return null
    }
    case 'app.language':
      return value === 'zh-CN' ? null : { field: key, message: 'V0.1 仅支持 zh-CN' }
    case 'chat.contextMessageLimit': {
      const limit = Number(value)
      if (!Number.isInteger(limit)) {
        return { field: key, message: '上下文条数必须是整数' }
      }
      if (limit < SETTING_LIMITS.contextMessageLimitMin || limit > SETTING_LIMITS.contextMessageLimitMax) {
        return {
          field: key,
          message: `上下文条数需在 ${SETTING_LIMITS.contextMessageLimitMin}–${SETTING_LIMITS.contextMessageLimitMax} 之间`,
        }
      }
      return null
    }
    case 'ui.floating.opacity': {
      const opacity = Number(value)
      if (Number.isNaN(opacity)) {
        return { field: key, message: '透明度必须是数字' }
      }
      if (opacity < SETTING_LIMITS.opacityMin || opacity > SETTING_LIMITS.opacityMax) {
        return {
          field: key,
          message: `透明度需在 ${SETTING_LIMITS.opacityMin}–${SETTING_LIMITS.opacityMax} 之间`,
        }
      }
      return null
    }
    case 'chat.autoTitle':
    case 'ui.floating.alwaysOnTop':
    case 'privacy.logPromptContent':
    case 'tray.enabled':
      return ['true', 'false'].includes(value.toLowerCase())
        ? null
        : { field: key, message: '取值必须是 true 或 false' }
    default:
      return null
  }
}

export const useSettingsStore = defineStore('settings', () => {
  const values = ref<Record<string, string>>({ ...SETTING_DEFAULTS })
  /** 服务端已保存的快照（用于计算 dirty 与失败回滚）。 */
  const saved = ref<Record<string, string>>({ ...SETTING_DEFAULTS })
  const loading = ref(false)
  const saving = ref(false)
  const loaded = ref(false)
  const lastError = ref<ApiError | null>(null)

  /** 与已保存快照不同的键。 */
  const dirtyKeys = computed(() =>
    Object.keys(values.value).filter((key) => values.value[key] !== saved.value[key]),
  )

  const isDirty = computed(() => dirtyKeys.value.length > 0)

  function get(key: string): string {
    return values.value[key] ?? SETTING_DEFAULTS[key] ?? ''
  }

  function getBoolean(key: string): boolean {
    return get(key) === 'true'
  }

  function getNumber(key: string): number {
    const value = Number(get(key))
    return Number.isNaN(value) ? 0 : value
  }

  /** 本地编辑（不提交）。 */
  function set(key: string, value: string): void {
    values.value = { ...values.value, [key]: value }
  }

  /** 校验当前所有变更键；返回全部错误。 */
  function validateDirty(): SettingValidationError[] {
    const errors: SettingValidationError[] = []
    for (const key of dirtyKeys.value) {
      const error = validateSetting(key, values.value[key])
      if (error) {
        errors.push(error)
      }
    }
    return errors
  }

  /** GET /settings。 */
  async function load(): Promise<void> {
    loading.value = true
    lastError.value = null
    try {
      const data = await httpGet<Record<string, string>>('/settings')
      values.value = { ...SETTING_DEFAULTS, ...data }
      saved.value = { ...values.value }
      loaded.value = true
    } catch (error) {
      lastError.value = error instanceof ApiError ? error : null
      throw error
    } finally {
      loading.value = false
    }
  }

  /**
   * PUT /settings（只提交变更键）。
   *
   * 失败时把 `values` 回滚到 `saved`，避免界面停留在"看起来已保存"的状态。
   */
  async function save(): Promise<Record<string, string>> {
    const errors = validateDirty()
    if (errors.length > 0) {
      throw new ApiError('COMMON_VALIDATION_FAILED', '参数校验失败', {
        details: { fields: errors },
      })
    }
    const keys = dirtyKeys.value
    if (keys.length === 0) {
      return values.value
    }

    const items: Record<string, string> = {}
    for (const key of keys) {
      items[key] = values.value[key]
    }

    saving.value = true
    lastError.value = null
    try {
      const data = await put<Record<string, string>>('/settings', { items })
      values.value = { ...SETTING_DEFAULTS, ...data }
      saved.value = { ...values.value }
      return values.value
    } catch (error) {
      // 回滚：保留服务端已确认的值
      values.value = { ...saved.value }
      lastError.value = error instanceof ApiError ? error : null
      throw error
    } finally {
      saving.value = false
    }
  }

  /** 放弃编辑，恢复为已保存值。 */
  function revert(): void {
    values.value = { ...saved.value }
  }

  return {
    values,
    saved,
    loading,
    saving,
    loaded,
    lastError,
    dirtyKeys,
    isDirty,
    get,
    getBoolean,
    getNumber,
    set,
    validateDirty,
    load,
    save,
    revert,
  }
})
