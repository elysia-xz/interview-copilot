import { BrowserWindow, ipcMain, nativeTheme } from 'electron'

import { IPC } from '@interview-copilot/shared'

import {
  floatingWindowExists,
  setFloatingAlwaysOnTop,
  setFloatingIgnoreMouseEvents,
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

  // 载荷字段以 shared 的 SetAlwaysOnTopPayload { enabled } / SetOpacityPayload { opacity } 为准。
  // （TASK-043 曾按 {value} 实现，因当时无人调用而未暴露；TASK-050 接入设置页时发现并修正。）
  ipcMain.handle(IPC.windowSetAlwaysOnTop, (_event, payload: { enabled?: boolean; value?: boolean }) => {
    const enabled = payload?.enabled ?? payload?.value
    if (typeof enabled !== 'boolean') {
      return { ok: false, code: 'INVALID_ARGUMENT' }
    }
    setFloatingAlwaysOnTop(enabled)
    // `applied` 表明是否已作用到真实窗口（未创建时为 false，仅记录偏好）
    return { ok: true, enabled, applied: floatingWindowExists(), target: 'floating' }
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

  ipcMain.handle(IPC.windowSetOpacity, (_event, payload: { opacity?: number; value?: number }) => {
    const opacity = payload?.opacity ?? payload?.value
    if (typeof opacity !== 'number') {
      return { ok: false, code: 'INVALID_ARGUMENT' }
    }
    const applied = setFloatingOpacity(opacity)
    // 只作用于悬浮窗；主窗口外观不受影响（`target` 明确作用域）
    return {
      ok: true,
      opacity: applied,
      applied: floatingWindowExists(),
      target: 'floating',
    }
  })

  // TASK-092：点击穿透。只接受 boolean ignore；只作用于悬浮窗（主窗口不受影响）。
  ipcMain.handle(IPC.windowSetIgnoreMouseEvents, (_event, payload: { ignore?: unknown }) => {
    const ignore = payload?.ignore
    if (typeof ignore !== 'boolean') {
      return { ok: false, code: 'INVALID_ARGUMENT' }
    }
    const applied = setFloatingIgnoreMouseEvents(ignore)
    return { ok: true, ignore, applied, target: 'floating' }
  })
}
