/**
 * 快捷键规则（TASK-045）：**复用 shared 的校验实现**，只在主进程侧补充
 * "注册结果结构"与"动作 → 行为"的映射。
 *
 * 之所以不各写一套：渲染层录制时用的是同一套 `validateAccelerator`，
 * 两边不一致会出现"界面允许但注册失败"的割裂体验。
 */

import {
  SHORTCUT_DEFAULTS as SHARED_DEFAULTS,
  isKnownShortcutAction,
  normalizeAccelerator,
  validateAccelerator,
  type ShortcutActionName,
} from '@interview-copilot/shared'

export { normalizeAccelerator, validateAccelerator }

/** 两个动作及默认 accelerator（基线 §6.2）。 */
export const SHORTCUT_DEFAULTS: Record<ShortcutActionName, string> = {
  toggle_floating: SHARED_DEFAULTS.toggle_floating,
  quick_send: SHARED_DEFAULTS.quick_send,
}

/** 是否为已知动作。 */
export function isKnownAction(action: string): action is ShortcutActionName {
  return isKnownShortcutAction(action)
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

export function effectOf(action: ShortcutActionName): TriggerEffect {
  return action === 'toggle_floating' ? 'toggle-floating' : 'focus-quick-send'
}