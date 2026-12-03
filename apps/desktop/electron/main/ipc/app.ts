import { app, BrowserWindow, ipcMain } from 'electron'
import { existsSync } from 'node:fs'
import { join } from 'node:path'

import { IPC, NOT_IMPLEMENTED, type AppInfo, type OkResult } from '@interview-copilot/shared'

import { openExternalSafely } from '../security/navigation'

/** `icp:app:*` 通道（TASK-009）。 */
export function registerAppIpc(): void {
  ipcMain.handle(IPC.appGetInfo, (): AppInfo => {
    const dataDir = app.getPath('userData')
    return {
      version: app.getVersion(),
      platform: 'win32',
      dataDir,
      // 日志目录与运行时版本用于「设置 / 关于」页展示（TASK-050）
      logDir: join(dataDir, 'logs'),
      versions: {
        electron: process.versions.electron ?? 'unknown',
        chrome: process.versions.chrome ?? 'unknown',
        node: process.versions.node ?? 'unknown',
      },
      isDev: !app.isPackaged,
    }
  })

  ipcMain.handle(IPC.appOpenExternal, (_event, payload: { url?: string }): OkResult => {
    const url = payload?.url
    if (typeof url !== 'string' || url.length === 0) {
      return { ok: false, code: 'INVALID_ARGUMENT', message: 'url 不能为空' }
    }
    const opened = openExternalSafely(url)
    return opened
      ? { ok: true }
      : { ok: false, code: 'INVALID_URL', message: '仅允许打开 http/https 链接' }
  })

  // TASK-052：打开日志目录（`<dataDir>/logs`），失败时回退到数据目录。
  // E2E 下**不真的调用 shell.openPath**，否则每个用例都会在用户桌面弹出资源管理器窗口。
  ipcMain.handle(IPC.appOpenLogDir, async (): Promise<OkResult> => {
    if (process.env.ICP_E2E === '1') {
      return { ok: true }
    }
    const { shell } = await import('electron')
    const logDir = join(app.getPath('userData'), 'logs')
    const error = await shell.openPath(existsSync(logDir) ? logDir : app.getPath('userData'))
    return error ? { ok: false, code: 'OPEN_FAILED', message: error } : { ok: true }
  })

  ipcMain.handle(IPC.appOpenDataDir, async (event): Promise<OkResult> => {
    if (process.env.ICP_E2E === '1') {
      return { ok: true }
    }
    const { shell } = await import('electron')
    const window = BrowserWindow.fromWebContents(event.sender)
    void shell.openPath(app.getPath('userData'))
    if (window) {
      window.focus()
    }
    return { ok: true }
  })
}

/** 供尚未实现的通道统一返回（避免抛未捕获异常）。 */
export function notImplemented(channel: string): { ok: false; code: string; message: string } {
  return { ok: false, code: NOT_IMPLEMENTED, message: `${channel} 尚未实现（后续任务补齐）` }
}
