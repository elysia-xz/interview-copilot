import { contextBridge, ipcRenderer } from 'electron'

import {
  IPC,
  type AlwaysOnTopResult,
  type AppInfo,
  type BackendEndpoint,
  type BackendStatusPayload,
  type IcpApi,
  type MaximizedResult,
  type OkResult,
  type OpacityResult,
  type OpenExternalPayload,
  type IgnoreMouseEventsResult,
  type SetAlwaysOnTopPayload,
  type SetIgnoreMouseEventsPayload,
  type SetOpacityPayload,
  type SetNativeThemePayload,
  type WindowMaximizedPayload,
  type ShortcutListResult,
  type ShortcutTriggeredPayload,
  type ShortcutUpdatePayload,
  type ShortcutUpdateResult,
  type WriteTextPayload,
} from '@interview-copilot/shared'

/** 订阅主进程事件，返回退订函数（避免渲染层无法解绑导致泄漏）。 */
function subscribe<T>(channel: string, listener: (payload: T) => void): () => void {
  const handler = (_event: Electron.IpcRendererEvent, payload: T): void => listener(payload)
  ipcRenderer.on(channel, handler)
  return () => {
    ipcRenderer.removeListener(channel, handler)
  }
}

/**
 * preload：只暴露基线 §5 列出的白名单方法（不暴露 Node/Electron 原生对象）。
 */
const api: IcpApi = {
  app: {
    getInfo: (): Promise<AppInfo> => ipcRenderer.invoke(IPC.appGetInfo),
    openExternal: (payload: OpenExternalPayload): Promise<OkResult> =>
      ipcRenderer.invoke(IPC.appOpenExternal, payload),
    openDataDir: (): Promise<OkResult> => ipcRenderer.invoke(IPC.appOpenDataDir),
    openLogDir: (): Promise<OkResult> => ipcRenderer.invoke(IPC.appOpenLogDir),
  },
  backend: {
    getEndpoint: (): Promise<BackendEndpoint> =>
      ipcRenderer.invoke(IPC.backendGetEndpoint) as Promise<BackendEndpoint>,
    onStatus: (listener: (payload: BackendStatusPayload) => void): (() => void) =>
      subscribe<BackendStatusPayload>(IPC.backendStatusEvent, listener),
  },
  window: {
    minimize: (): Promise<OkResult> => ipcRenderer.invoke(IPC.windowMinimize),
    maximize: (): Promise<OkResult> => ipcRenderer.invoke(IPC.windowMaximize),
    close: (): Promise<OkResult> => ipcRenderer.invoke(IPC.windowClose),
    isMaximized: (): Promise<MaximizedResult> => ipcRenderer.invoke(IPC.windowIsMaximized),
    toggleFloating: (): Promise<{ visible: boolean }> =>
      ipcRenderer.invoke(IPC.windowToggleFloating),
    openMain: (): Promise<OkResult> => ipcRenderer.invoke(IPC.windowOpenMain),
    setAlwaysOnTop: (payload: SetAlwaysOnTopPayload): Promise<AlwaysOnTopResult> =>
      ipcRenderer.invoke(IPC.windowSetAlwaysOnTop, payload),
    setOpacity: (payload: SetOpacityPayload): Promise<OpacityResult> =>
      ipcRenderer.invoke(IPC.windowSetOpacity, payload),
    setIgnoreMouseEvents: (
      payload: SetIgnoreMouseEventsPayload,
    ): Promise<IgnoreMouseEventsResult> =>
      ipcRenderer.invoke(IPC.windowSetIgnoreMouseEvents, payload),
    onWindowMaximized: (listener: (payload: WindowMaximizedPayload) => void): (() => void) =>
      subscribe<WindowMaximizedPayload>(IPC.windowMaximizedEvent, listener),
    setNativeTheme: (payload: SetNativeThemePayload): Promise<OkResult> =>
      ipcRenderer.invoke(IPC.windowSetNativeTheme, payload),
  },
  shortcut: {
    list: (): Promise<ShortcutListResult> => ipcRenderer.invoke(IPC.shortcutList),
    update: (payload: ShortcutUpdatePayload): Promise<ShortcutUpdateResult> =>
      ipcRenderer.invoke(IPC.shortcutUpdate, payload),
    onTriggered: (listener: (payload: ShortcutTriggeredPayload) => void): (() => void) =>
      subscribe<ShortcutTriggeredPayload>(IPC.shortcutTriggeredEvent, listener),
  },
  clipboard: {
    writeText: (payload: WriteTextPayload): Promise<OkResult> =>
      ipcRenderer.invoke(IPC.clipboardWriteText, payload),
  },
}

contextBridge.exposeInMainWorld('icp', api)
