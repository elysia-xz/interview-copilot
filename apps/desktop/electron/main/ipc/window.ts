import { BrowserWindow, ipcMain, nativeTheme } from 'electron'

import { IPC } from '@interview-copilot/shared'

import {
  setFloatingAlwaysOnTop,
  setFloatingOpacity,
  toggleFloatingWindow,
} from '../windows/floating-window'
import { focusMainWindow } from '../windows/main-window'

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

  // TASK-043：悬浮窗控制
  ipcMain.handle(IPC.windowToggleFloating, () => {
    const { visible } = toggleFloatingWindow()
    return { ok: true, visible }
  })

  ipcMain.handle(IPC.windowSetAlwaysOnTop, (_event, payload: { value?: boolean }) => {
    if (typeof payload?.value !== 'boolean') {
      return { ok: false, code: 'INVALID_ARGUMENT' }
    }
    setFloatingAlwaysOnTop(payload.value)
    return { ok: true }
  })

  // TASK-048：主题同步（只影响原生控件与滚动条，不改变页面内容）
  ipcMain.handle(IPC.windowSetNativeTheme, (_event, payload: { theme?: string }) => {
    const theme = payload?.theme
    if (theme !== 'system' && theme !== 'light' && theme !== 'dark') {
      return { ok: false, code: 'INVALID_ARGUMENT' }
    }
    nativeTheme.themeSource = theme
    return { ok: true }
  })

  ipcMain.handle(IPC.windowSetOpacity, (_event, payload: { value?: number }) => {
    if (typeof payload?.value !== 'number') {
      return { ok: false, code: 'INVALID_ARGUMENT' }
    }
    const applied = setFloatingOpacity(payload.value)
    return { ok: true, opacity: applied }
  })
}
