/**
 * 快捷键录制与展示（TASK-046，纯函数部分）。
 *
 * 把「键盘事件 → Electron accelerator」的转换与校验独立出来，
 * 便于单测覆盖各种组合（含 Windows 特有修饰键、功能键、非法输入）。
 */

/** 录制时被按下的物理键信息（与 DOM KeyboardEvent 解耦，便于测试）。 */
export interface RecordedKey {
  key: string
  code?: string
  ctrlKey?: boolean
  shiftKey?: boolean
  altKey?: boolean
  metaKey?: boolean
}

const MODIFIER_KEYS = new Set([
  'Control',
  'Shift',
  'Alt',
  'Meta',
  'OS',
  'AltGraph',
  'CapsLock',
  'Tab',
  'Escape',
  'Esc',
])

/** 特殊键名映射（DOM `key` → Electron accelerator 键名）。 */
const SPECIAL_KEYS: Record<string, string> = {
  ' ': 'Space',
  Escape: 'Escape',
  Esc: 'Escape',
  Enter: 'Enter',
  Return: 'Enter',
  Backspace: 'Backspace',
  Delete: 'Delete',
  Insert: 'Insert',
  Home: 'Home',
  End: 'End',
  PageUp: 'PageUp',
  PageDown: 'PageDown',
  ArrowUp: 'Up',
  ArrowDown: 'Down',
  ArrowLeft: 'Left',
  ArrowRight: 'Right',
  '+': 'Plus',
  '-': 'Minus',
  ',': 'Comma',
  '.': 'Period',
  '/': 'Slash',
  '\\': 'Backslash',
  ';': 'Semicolon',
  "'": 'Quote',
  '`': 'Backquote',
  '[': 'BracketLeft',
  ']': 'BracketRight',
}

/** 该按键本身是否只是修饰键（录制时应忽略，等待主键）。 */
export function isModifierOnly(key: string): boolean {
  return MODIFIER_KEYS.has(key)
}

/**
 * 把一次按键转换为 accelerator 字符串。
 *
 * @returns 形如 `CommandOrControl+Shift+Space`；仅按下修饰键时返回 `null`
 */
export function toAccelerator(input: RecordedKey): string | null {
  const key = input.key
  if (!key || isModifierOnly(key)) {
    return null
  }

  const parts: string[] = []
  // Windows 上 Ctrl 统一映射为 CommandOrControl，便于跨平台一致的默认值
  if (input.ctrlKey) {
    parts.push('CommandOrControl')
  }
  if (input.metaKey) {
    parts.push('Super')
  }
  if (input.altKey) {
    parts.push('Alt')
  }
  if (input.shiftKey) {
    parts.push('Shift')
  }

  const main = SPECIAL_KEYS[key] ?? (key.length === 1 ? key.toUpperCase() : key)
  parts.push(main)
  return parts.join('+')
}

/** 录制态提示文案。 */
export const RECORDING_HINT = '请按下新的组合键（需包含 Ctrl / Alt / Shift 之一），Esc 取消'

/** 动作 → 设置键名（与后端 `ui.shortcut.*` 一致）。 */
export const SHORTCUT_SETTING_KEYS = {
  toggle_floating: 'ui.shortcut.toggleFloating',
  quick_send: 'ui.shortcut.quickSend',
} as const

/** 动作 → 中文名。 */
export const SHORTCUT_LABELS = {
  toggle_floating: '显示/隐藏悬浮窗',
  quick_send: '快捷发送（聚焦输入）',
} as const

/** 恢复默认值。 */
export { SHORTCUT_DEFAULTS as SHORTCUT_DEFAULT_VALUES } from '@interview-copilot/shared'

export { formatAccelerator } from '@interview-copilot/shared'
