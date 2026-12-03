/**
 * Accelerator 校验（TASK-045/046 共用）。
 *
 * 放在 shared 是为了**主进程与渲染进程用同一套规则**：
 * 主进程用它决定是否注册，渲染层用它做即时反馈。
 * 若两边各写一套，很容易出现"界面允许但注册失败"的不一致。
 */

/** 两个动作及默认 accelerator（基线 §6.2）。 */
export const SHORTCUT_DEFAULTS = {
  toggle_floating: 'CommandOrControl+Shift+Space',
  quick_send: 'CommandOrControl+Shift+Enter',
} as const

export type ShortcutActionName = keyof typeof SHORTCUT_DEFAULTS

const MODIFIERS = new Set([
  'command',
  'cmd',
  'control',
  'ctrl',
  'commandorcontrol',
  'cmdorctrl',
  'alt',
  'option',
  'altgr',
  'shift',
  'super',
  'meta',
])

/** 允许的按键名：字母/数字/功能键/常用符号键。 */
const KEY_PATTERN =
  /^(?:[A-Z0-9]|F[1-9]|F1[0-2]|Space|Enter|Return|Tab|Escape|Esc|Backspace|Delete|Insert|Home|End|PageUp|PageDown|Up|Down|Left|Right|Plus|Minus|Comma|Period|Slash|Backslash|Semicolon|Quote|Backquote|BracketLeft|BracketRight)$/i

export interface AcceleratorCheck {
  valid: boolean
  /** 校验失败原因（中文，可直接展示）。 */
  reason?: string
}

/**
 * 校验 accelerator 是否合法。
 *
 * 规则：至少 1 个修饰键 + 恰好 1 个主键；不接受空串、纯修饰键、重复修饰键。
 */
export function validateAccelerator(accelerator: string): AcceleratorCheck {
  const value = (accelerator ?? '').trim()
  if (!value) {
    return { valid: false, reason: '快捷键不能为空' }
  }

  const parts = value.split('+').map((part) => part.trim())
  if (parts.some((part) => part.length === 0)) {
    return { valid: false, reason: '快捷键格式非法（存在空片段）' }
  }
  if (parts.length < 2) {
    return { valid: false, reason: '快捷键至少需要一个修饰键和一个按键' }
  }

  const key = parts[parts.length - 1]
  const modifiers = parts.slice(0, -1)

  if (!KEY_PATTERN.test(key)) {
    return { valid: false, reason: `不支持的按键：${key}` }
  }

  const seen = new Set<string>()
  for (const modifier of modifiers) {
    const normalized = modifier.toLowerCase()
    if (!MODIFIERS.has(normalized)) {
      return { valid: false, reason: `不支持的修饰键：${modifier}` }
    }
    if (seen.has(normalized)) {
      return { valid: false, reason: `修饰键重复：${modifier}` }
    }
    seen.add(normalized)
  }

  return { valid: true }
}

/** 规范化（去空白片段）。 */
export function normalizeAccelerator(accelerator: string): string {
  return (accelerator ?? '')
    .split('+')
    .map((part) => part.trim())
    .filter((part) => part.length > 0)
    .join('+')
}

/** 是否为已知动作。 */
export function isKnownShortcutAction(action: string): action is ShortcutActionName {
  return action === 'toggle_floating' || action === 'quick_send'
}

/** 展示用：转成 Windows 风格可读文本（仅展示，不参与校验）。 */
export function formatAccelerator(accelerator: string): string {
  if (!accelerator) {
    return '（未设置）'
  }
  return accelerator
    .split('+')
    .map((part) => {
      const normalized = part.trim().toLowerCase()
      if (normalized === 'commandorcontrol' || normalized === 'cmdorctrl' || normalized === 'control' || normalized === 'ctrl') {
        return 'Ctrl'
      }
      if (normalized === 'command' || normalized === 'cmd' || normalized === 'super' || normalized === 'meta') {
        return 'Win'
      }
      if (normalized === 'alt' || normalized === 'option') {
        return 'Alt'
      }
      if (normalized === 'shift') {
        return 'Shift'
      }
      return part
    })
    .join(' + ')
}
