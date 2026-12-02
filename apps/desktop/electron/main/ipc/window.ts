import { BrowserWindow, ipcMain } from 'electron'

import { IPC } from '@interview-copilot/shared'

import { focusMainWindow } from '../windows/main-window'
import { notImplemented } from './app'

function windowOf(event: Electron.IpcMainInvokeEvent): BrowserWindow | null {
  return BrowserWindow.fromWebContents(event.sender)
}

/**
 * `icp:window:*` 通道（TASK-009）。
 *
 * 本任务实现基础窗口控制；悬浮窗（toggle-floating / set-always-on-top / set-opacity）
 * 在 TASK-043 起实现，当前返回 NOT_IMPLEMENTED（不抛未捕获异常）。
 */
export function registerWindowIpc(): void {
  ipcMain.handle(IPC.windowMinimize, (event) => {
    windowOf(event)?.minimize()
    return { ok: true }
  })

  ipcMain.handle(IPC.windowMaximize, (event) => {
    const window = windowOf(event)
    if (!window) {
      return { ok: false, code: 'NO_WINDOW' }
    }
    if (window.isMaximized()) {
      window.unmaximize()
    } else {
      window.maximize()
    }
    return { ok: true }
  })

  ipcMain.handle(IPC.windowClose, (event) => {
    windowOf(event)?.close()
    return { ok: true }
  })

  ipcMain.handle(IPC.windowIsMaximized, (event) => {
    const window = windowOf(event)
    return { maximized: window ? window.isMaximized() : false }
  })

  ipcMain.handle(IPC.windowOpenMain, () => {
    focusMainWindow()
    return { ok: true }
  })

  ipcMain.handle(IPC.windowToggleFloating, () => notImplemented(IPC.windowToggleFloating))
  ipcMain.handle(IPC.windowSetAlwaysOnTop, () => notImplemented(IPC.windowSetAlwaysOnTop))
  ipcMain.handle(IPC.windowSetOpacity, () => notImplemented(IPC.windowSetOpacity))
}
