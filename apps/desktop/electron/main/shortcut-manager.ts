/**
 * 全局快捷键管理器（TASK-045）。
 *
 * 职责：
 * 1. 从后端设置读取 `ui.shortcut.*` 并注册；
 * 2. `list()` 返回当前状态（含 `registered`）；
 * 3. `update(action, accelerator)` 先校验再重注册，失败时**保留原注册**；
 * 4. 触发时执行动作（`toggle_floating` 显隐悬浮窗；`quick_send` 显示悬浮窗并广播事件）；
 * 5. 退出时 `unregisterAll`。
 *
 * 平台约束：`globalShortcut` 仅在 app ready 后可用；注册冲突不阻塞启动，只记录 WARN。
 */

import { globalShortcut } from 'electron'
import { BrowserWindow } from 'electron'

import {
  IPC,
  type ShortcutAction,
  type ShortcutItem,
  type ShortcutTriggeredPayload,
} from '@interview-copilot/shared'

import { showFloatingWindow, toggleFloatingWindow } from './windows/floating-window'
import {
  SHORTCUT_DEFAULTS,
  effectOf,
  isKnownAction,
  normalizeAccelerator,
  outcomeFromRegister,
  validateAccelerator,
  type RegisterOutcome,
} from './shortcut-rules'

/** 当前各动作的 accelerator 与注册状态。 */
const state: Record<ShortcutAction, { accelerator: string; registered: boolean }> = {
  toggle_floating: { accelerator: SHORTCUT_DEFAULTS.toggle_floating, registered: false },
  quick_send: { accelerator: SHORTCUT_DEFAULTS.quick_send, registered: false },
}

/** 广播触发事件给所有渲染进程（悬浮窗与主窗口都能收到）。 */
function broadcastTriggered(action: ShortcutAction): void {
  const payload: ShortcutTriggeredPayload = { action }
  for (const window of BrowserWindow.getAllWindows()) {
    if (!window.isDestroyed()) {
      window.webContents.send(IPC.shortcutTriggeredEvent, payload)
    }
  }
}

/** 执行动作。 */
function runAction(action: ShortcutAction): void {
  if (effectOf(action) === 'toggle-floating') {
    toggleFloatingWindow()
  } else {
    // quick_send：先把悬浮窗显示出来，再通知渲染层聚焦输入（不自动发送）
    showFloatingWindow()
  }
  broadcastTriggered(action)
}

/** 注册单个动作（先注销旧的，避免重复注册失败）。 */
function registerOne(action: ShortcutAction, accelerator: string): RegisterOutcome {
  const check = validateAccelerator(accelerator)
  if (!check.valid) {
    return { ok: false, reason: 'invalid', message: check.reason ?? '快捷键格式非法' }
  }

  const previous = state[action].accelerator
  if (state[action].registered) {
    globalShortcut.unregister(previous)
    state[action].registered = false
  }

  let registered = false
  try {
    registered = globalShortcut.register(accelerator, () => runAction(action))
  } catch {
    registered = false
  }

  const outcome = outcomeFromRegister(accelerator, registered)
  if (outcome.ok) {
    state[action] = { accelerator, registered: true }
    return outcome
  }

  // 失败：尝试恢复原快捷键（若原来注册成功过）
  if (previous !== accelerator && validateAccelerator(previous).valid) {
    try {
      const restored = globalShortcut.register(previous, () => runAction(action))
      state[action] = { accelerator: previous, registered: restored }
    } catch {
      state[action] = { accelerator: previous, registered: false }
    }
  }
  return outcome
}

/**
 * 按设置注册全部快捷键（应用 READY 后调用）。
 *
 * @param settings 后端 `GET /settings` 返回的字符串映射
 */
export function applyShortcutSettings(settings: Record<string, string>): ShortcutItem[] {
  const toggle = settings['ui.shortcut.toggleFloating'] ?? SHORTCUT_DEFAULTS.toggle_floating
  const quick = settings['ui.shortcut.quickSend'] ?? SHORTCUT_DEFAULTS.quick_send

  const toggleOutcome = registerOne('toggle_floating', normalizeAccelerator(toggle))
  if (!toggleOutcome.ok) {
    console.warn('[shortcut] toggle_floating 注册失败', toggleOutcome)
  }
  const quickOutcome = registerOne('quick_send', normalizeAccelerator(quick))
  if (!quickOutcome.ok) {
    console.warn('[shortcut] quick_send 注册失败', quickOutcome)
  }
  return listShortcuts()
}

/** 当前快捷键列表（`icp:shortcut:list`）。 */
export function listShortcuts(): ShortcutItem[] {
  return (['toggle_floating', 'quick_send'] as ShortcutAction[]).map((action) => ({
    action,
    accelerator: state[action].accelerator,
    registered: state[action].registered,
  }))
}

/** 更新单个动作的快捷键（`icp:shortcut:update`）。 */
export function updateShortcut(action: string, accelerator: string): RegisterOutcome {
  if (!isKnownAction(action)) {
    return { ok: false, reason: 'invalid', message: '未知的快捷键动作' }
  }
  return registerOne(action, normalizeAccelerator(accelerator))
}

/** 退出时注销全部（`unregisterAll`，避免系统级占用残留）。 */
export function disposeShortcuts(): void {
  try {
    globalShortcut.unregisterAll()
  } catch {
    // 退出阶段失败无需上报
  }
  for (const action of ['toggle_floating', 'quick_send'] as ShortcutAction[]) {
    state[action].registered = false
  }
}

/** 测试/诊断：当前状态快照。 */
export function shortcutState(): Record<ShortcutAction, { accelerator: string; registered: boolean }> {
  return {
    toggle_floating: { ...state.toggle_floating },
    quick_send: { ...state.quick_send },
  }
}
