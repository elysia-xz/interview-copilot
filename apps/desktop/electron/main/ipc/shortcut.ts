/**
 * `icp:shortcut:*` 通道（TASK-045）。
 *
 * 说明：持久化由渲染层调用 `PUT /settings` 完成（ADR-012：主进程不直接写业务设置），
 * 主进程只负责"应用中的注册状态"。
 */

import { ipcMain } from 'electron'

import { IPC } from '@interview-copilot/shared'

import { listShortcuts, updateShortcut } from '../shortcut-manager'

export function registerShortcutIpc(): void {
  ipcMain.handle(IPC.shortcutList, () => ({ items: listShortcuts() }))

  ipcMain.handle(IPC.shortcutUpdate, (_event, payload: { action?: string; accelerator?: string }) => {
    if (typeof payload?.action !== 'string' || typeof payload?.accelerator !== 'string') {
      return { ok: false, reason: 'invalid', message: '参数不完整' }
    }
    return updateShortcut(payload.action, payload.accelerator)
  })
}
