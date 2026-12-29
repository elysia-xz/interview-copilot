/**
 * IPC 契约（基线 §5）：通道名与载荷类型。
 *
 * 通道命名：invoke/handle 用 `icp:<domain>:<action>`；主进程推送事件用 `icp:event:<name>`。
 * preload 只暴露本文件列出的方法，禁止额外暴露。
 */

export const IPC = {
  appGetInfo: 'icp:app:get-info',
  appOpenExternal: 'icp:app:open-external',
  appOpenDataDir: 'icp:app:open-data-dir',
  // TASK-052：打开日志目录（后端启动失败时引导用户查看日志）
  appOpenLogDir: 'icp:app:open-log-dir',

  backendGetEndpoint: 'icp:backend:get-endpoint',
  backendStatusEvent: 'icp:event:backend-status',

  windowMinimize: 'icp:window:minimize',
  windowMaximize: 'icp:window:maximize',
  windowClose: 'icp:window:close',
  windowIsMaximized: 'icp:window:is-maximized',
  windowToggleFloating: 'icp:window:toggle-floating',
  windowOpenMain: 'icp:window:open-main',
  windowSetAlwaysOnTop: 'icp:window:set-always-on-top',
  windowSetOpacity: 'icp:window:set-opacity',
  // TASK-092（V0.3 技术验证）：悬浮窗点击穿透开关与恢复
  windowSetIgnoreMouseEvents: 'icp:window:set-ignore-mouse-events',
  // TASK-048：渲染层切换主题时同步主进程 nativeTheme（影响原生控件/滚动条）
  windowSetNativeTheme: 'icp:window:set-native-theme',

  shortcutList: 'icp:shortcut:list',
  shortcutUpdate: 'icp:shortcut:update',
  shortcutTriggeredEvent: 'icp:event:shortcut-triggered',
  // TASK-052：窗口最大化状态变化（标题栏图标同步）
  windowMaximizedEvent: 'icp:event:window-maximized',

  clipboardWriteText: 'icp:clipboard:write-text',
} as const

/** 所有 invoke 通道名（供契约测试核对 preload 暴露面）。 */
export const INVOKE_CHANNELS = [
  IPC.appGetInfo,
  IPC.appOpenExternal,
  IPC.appOpenDataDir,
  IPC.appOpenLogDir,
  IPC.backendGetEndpoint,
  IPC.windowMinimize,
  IPC.windowMaximize,
  IPC.windowClose,
  IPC.windowIsMaximized,
  IPC.windowToggleFloating,
  IPC.windowOpenMain,
  IPC.windowSetAlwaysOnTop,
  IPC.windowSetOpacity,
  IPC.windowSetIgnoreMouseEvents,
  IPC.windowSetNativeTheme,
  IPC.shortcutList,
  IPC.shortcutUpdate,
  IPC.clipboardWriteText,
] as const

/** 主进程 → 渲染进程的事件通道。 */
export const EVENT_CHANNELS = [
  IPC.backendStatusEvent,
  IPC.shortcutTriggeredEvent,
  IPC.windowMaximizedEvent,
] as const

export type BackendStatus = 'STARTING' | 'READY' | 'FAILED' | 'STOPPED'

export interface AppInfo {
  version: string
  platform: 'win32'
  dataDir: string
  /** 日志目录（`<dataDir>/logs`），TASK-050 起提供。 */
  logDir?: string
  /** 运行时版本（关于页展示），TASK-050 起提供。 */
  versions?: {
    electron: string
    chrome: string
    node: string
  }
  isDev: boolean
}

export interface BackendEndpoint {
  apiBase: string
  token: string
  status: BackendStatus
  message?: string
}

export interface BackendStatusPayload {
  status: BackendStatus
  message?: string
}

export type ShortcutAction = 'toggle_floating' | 'quick_send'

export interface WindowMaximizedPayload {
  maximized: boolean
}

export interface ShortcutTriggeredPayload {
  action: ShortcutAction
}

export interface ShortcutItem {
  action: ShortcutAction
  accelerator: string
  registered: boolean
}

export interface OkResult {
  ok: boolean
  code?: string
  message?: string
}

export interface MaximizedResult {
  maximized: boolean
}

export interface AlwaysOnTopResult {
  enabled: boolean
}

export interface OpacityResult {
  opacity: number
}

/** TASK-092：仅悬浮窗生效；ignore=false 恢复鼠标交互。 */
export interface SetIgnoreMouseEventsPayload {
  ignore: boolean
}

export interface IgnoreMouseEventsResult {
  ok: boolean
  ignore?: boolean
  /** 是否已作用到真实悬浮窗（未创建时为 false，仅记录状态，创建时套用）。 */
  applied?: boolean
  target?: 'floating'
  code?: string
}

export interface ShortcutListResult {
  items: ShortcutItem[]
}

export interface ShortcutUpdateResult {
  ok: boolean
  conflict?: string
}

export interface SetNativeThemePayload {
  theme: 'system' | 'light' | 'dark'
}

export interface OpenExternalPayload {
  url: string
}

export interface SetAlwaysOnTopPayload {
  enabled: boolean
}

export interface SetOpacityPayload {
  opacity: number
}

export interface ShortcutUpdatePayload {
  action: ShortcutAction
  accelerator: string
}

export interface WriteTextPayload {
  text: string
}

/** 未实现通道的统一返回码。 */
export const NOT_IMPLEMENTED = 'NOT_IMPLEMENTED'

/**
 * preload 暴露给渲染进程的 `window.icp` 结构。
 *
 * 与基线 §5 通道表一一对应；新增方法必须先更新基线。
 */
export interface IcpApi {
  app: {
    getInfo(): Promise<AppInfo>
    openExternal(payload: OpenExternalPayload): Promise<OkResult>
    openDataDir(): Promise<OkResult>
    /** TASK-052：打开日志目录（<dataDir>/logs）。 */
    openLogDir(): Promise<OkResult>
  }
  backend: {
    getEndpoint(): Promise<BackendEndpoint>
    onStatus(listener: (payload: BackendStatusPayload) => void): () => void
  }
  window: {
    minimize(): Promise<OkResult>
    maximize(): Promise<OkResult>
    close(): Promise<OkResult>
    isMaximized(): Promise<MaximizedResult>
    toggleFloating(): Promise<{ visible: boolean }>
    openMain(): Promise<OkResult>
    setAlwaysOnTop(payload: SetAlwaysOnTopPayload): Promise<AlwaysOnTopResult>
    setOpacity(payload: SetOpacityPayload): Promise<OpacityResult>
    /** TASK-092：悬浮窗点击穿透（仅悬浮窗；ignore=false 恢复鼠标交互）。 */
    setIgnoreMouseEvents(payload: SetIgnoreMouseEventsPayload): Promise<IgnoreMouseEventsResult>
    /** TASK-052：订阅最大化状态变化（返回取消订阅函数）。 */
    onWindowMaximized(listener: (payload: WindowMaximizedPayload) => void): () => void
    /** TASK-048：同步主进程原生主题（system/light/dark）。 */
    setNativeTheme(payload: SetNativeThemePayload): Promise<OkResult>
  }
  shortcut: {
    list(): Promise<ShortcutListResult>
    update(payload: ShortcutUpdatePayload): Promise<ShortcutUpdateResult>
    onTriggered(listener: (payload: ShortcutTriggeredPayload) => void): () => void
  }
  clipboard: {
    writeText(payload: WriteTextPayload): Promise<OkResult>
  }
}
