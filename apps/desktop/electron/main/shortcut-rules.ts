/**
 * 快捷键核心逻辑（TASK-045，纯函数部分）。
 *
 * 与 Electron `globalShortcut` 解耦：这里只做
 * **accelerator 校验 / 动作映射 / 注册结果结构**，
 * 便于在 vitest 中覆盖边界（真实注册由 `shortcut-manager.ts` 完成）。
 */

import type { ShortcutAction } from '@interview-copilot/shared'

/** 两个动作及默认 accelerator（基线 §6.2）。 */
export const SHORTCUT_DEFAULTS: Record<ShortcutAction, string> = {
  toggle_floating: 'CommandOrControl+Shift+Space',
  quick_send: 'CommandOrControl+Shift+Enter',
}

/** 修饰键允许的写法（Electron accelerator 语法）。 */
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

/** 允许的按键名（覆盖 V0.1 需要的范围：字母/数字/功能键/常用符号键）。 */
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

/** 把 accelerator 规范化（统一大小写与顺序不影响语义，仅去空白）。 */
export function normalizeAccelerator(accelerator: string): string {
  return (accelerator ?? '')
    .split('+')
    .map((part) => part.trim())
    .filter((part) => part.length > 0)
    .join('+')
}

/** 是否为已知动作。 */
export function isKnownAction(action: string): action is ShortcutAction {
  return action === 'toggle_floating' || action === 'quick_send'
}

/**
 * 注册结果（与 IPC 返回结构一致）。
 *
 * `conflict` 用于把"该组合键已被其它应用占用"与"更新成功"区分开。
 */
export type RegisterOutcome =
  | { ok: true }
  | { ok: false; reason: 'invalid'; message: string }
  | { ok: false; reason: 'conflict'; conflict: string }

/** 根据 `globalShortcut.register` 的返回值构造结果。 */
export function outcomeFromRegister(
  accelerator: string,
  registered: boolean,
): RegisterOutcome {
  const check = validateAccelerator(accelerator)
  if (!check.valid) {
    return { ok: false, reason: 'invalid', message: check.reason ?? '快捷键格式非法' }
  }
  if (!registered) {
    return { ok: false, reason: 'conflict', conflict: accelerator }
  }
  return { ok: true }
}

/** 动作 → 触发后的行为（供主进程分支与测试断言）。 */
export type TriggerEffect = 'toggle-floating' | 'focus-quick-send'

export function effectOf(action: ShortcutAction): TriggerEffect {
  return action === 'toggle_floating' ? 'toggle-floating' : 'focus-quick-send'
}
