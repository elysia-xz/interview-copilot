import { clipboard, ipcMain } from 'electron'

import { IPC, type OkResult } from '@interview-copilot/shared'

import { notImplemented } from './app'
import { registerAppIpc } from './app'
import { registerWindowIpc } from './window'

/**
 * 注册全部 IPC handler（TASK-009）。
 *
 * 尚未实现的通道返回 NOT_IMPLEMENTED 而不是抛错，保证渲染进程拿到可处理的失败结果：
 * - `icp:backend:get-endpoint` → TASK-011
 * - `icp:shortcut:*` → TASK-045/046
 */
export function registerIpcHandlers(): void {
  registerAppIpc()
  registerWindowIpc()

  ipcMain.handle(IPC.backendGetEndpoint, () => notImplemented(IPC.backendGetEndpoint))
  ipcMain.handle(IPC.shortcutList, () => notImplemented(IPC.shortcutList))
  ipcMain.handle(IPC.shortcutUpdate, () => notImplemented(IPC.shortcutUpdate))

  // 剪贴板能力简单且无副作用，直接实现（TASK-017 复制答案使用）
  ipcMain.handle(IPC.clipboardWriteText, (_event, payload: { text?: string }): OkResult => {
    if (typeof payload?.text !== 'string') {
      return { ok: false, code: 'INVALID_ARGUMENT', message: 'text 必须为字符串' }
    }
    clipboard.writeText(payload.text)
    return { ok: true }
  })
}
