/**
 * 悬浮窗（TASK-043）。
 *
 * 设计要点：
 * - **frameless + 置顶**：无系统边框，默认 `alwaysOnTop`；
 * - **关闭即隐藏**：`close` 事件 `preventDefault()` 后 `hide()`，不销毁窗口
 *   （真正销毁只发生在应用退出流程），保证再次 toggle 时几何/渲染状态还在；
 * - **单实例**：模块级持有唯一引用；
 * - 不启用 `setContentProtection`（不做"防截屏"这类隐蔽能力）。
 */

import { BrowserWindow, screen } from 'electron'
import { join } from 'node:path'

import {
  FLOATING_OPACITY_DEFAULT,
  FLOATING_OPACITY_MAX,
  FLOATING_OPACITY_MIN,
  FLOATING_WINDOW_MAX_HEIGHT,
  FLOATING_WINDOW_MAX_WIDTH,
  FLOATING_WINDOW_MIN_HEIGHT,
  FLOATING_WINDOW_MIN_WIDTH,
} from '@interview-copilot/shared'

import { loadFloatingBounds, saveFloatingBounds } from '../store/window-state'
import { clampOpacity } from './floating-prefs'
import { defaultFloatingBounds, nextToggleAction, sanitizeFloating } from './floating-geometry'

let floatingWindow: BrowserWindow | null = null
let alwaysOnTop = true
let opacity = FLOATING_OPACITY_DEFAULT
/** TASK-092：点击穿透状态（仅悬浮窗；不持久化，重启/退出后恢复默认 false）。 */
let ignoreMouseEvents = false


function primaryWorkArea(): { x: number; y: number; width: number; height: number } {
  const display = screen.getPrimaryDisplay()
  return display.workArea
}

function allWorkAreas(): Array<{ x: number; y: number; width: number; height: number }> {
  return screen.getAllDisplays().map((display) => display.workArea)
}

/** 计算初始几何：优先用持久化值，越界则回退到默认位置。 */
function initialBounds(): { width: number; height: number; x: number; y: number } {
  const saved = loadFloatingBounds()
  const fallback = defaultFloatingBounds(primaryWorkArea())
  if (!saved) {
    return fallback
  }
  const sanitized = sanitizeFloating(saved, allWorkAreas())
  return {
    width: sanitized.width,
    height: sanitized.height,
    x: sanitized.x ?? fallback.x,
    y: sanitized.y ?? fallback.y,
  }
}

/** 创建（或复用）悬浮窗。窗口不自动显示。 */
export function createFloatingWindow(): BrowserWindow {
  if (floatingWindow && !floatingWindow.isDestroyed()) {
    return floatingWindow
  }

  const bounds = initialBounds()

  floatingWindow = new BrowserWindow({
    width: bounds.width,
    height: bounds.height,
    x: bounds.x,
    y: bounds.y,
    minWidth: FLOATING_WINDOW_MIN_WIDTH,
    minHeight: FLOATING_WINDOW_MIN_HEIGHT,
    maxWidth: FLOATING_WINDOW_MAX_WIDTH,
    maxHeight: FLOATING_WINDOW_MAX_HEIGHT,
    show: false,
    frame: false,
    resizable: true,
    movable: true,
    minimizable: false,
    maximizable: false,
    fullscreenable: false,
    alwaysOnTop,
    skipTaskbar: false,
    backgroundColor: '#0f1115',
    // 标题明确标识为 AI 辅助，不做伪装
    title: 'Interview Copilot — AI 辅助',
    webPreferences: {
      preload: join(__dirname, '../preload/index.js'),
      contextIsolation: true,
      nodeIntegration: false,
      sandbox: true,
      webviewTag: false,
    },
  })

  floatingWindow.setOpacity(opacity)
  if (alwaysOnTop) {
    floatingWindow.setAlwaysOnTop(true, 'floating')
  }
  applyIgnoreMouseEvents(floatingWindow)

  // 加载悬浮窗路由（hash 模式）
  const devUrl = process.env.ELECTRON_RENDERER_URL
  if (devUrl) {
    void floatingWindow.loadURL(`${devUrl}#/floating`)
  } else {
    void floatingWindow.loadFile(join(__dirname, '../renderer/index.html'), { hash: '/floating' })
  }

  // 页面 <title> 会覆盖窗口标题（Electron 默认行为），导致主窗口与悬浮窗同名。
  // 这里拦截并固定标题，保证悬浮窗可辨识、且明确标注为 AI 辅助（不做伪装）。
  const floatingTitle = 'Interview Copilot — AI 辅助'
  floatingWindow.on('page-title-updated', (event) => {
    event.preventDefault()
    floatingWindow?.setTitle(floatingTitle)
  })

  // 关闭即隐藏：不销毁，避免丢失几何与渲染状态
  floatingWindow.on('close', (event) => {
    if (!floatingWindow || floatingWindow.isDestroyed()) {
      return
    }
    event.preventDefault()
    floatingWindow.hide()
  })

  // 几何变化时持久化（移动/缩放结束都会触发）
  const persist = (): void => {
    if (!floatingWindow || floatingWindow.isDestroyed()) {
      return
    }
    const [width, height] = floatingWindow.getSize()
    const [x, y] = floatingWindow.getPosition()
    saveFloatingBounds({ width, height, x, y })
  }
  floatingWindow.on('resize', persist)
  floatingWindow.on('move', persist)

  floatingWindow.on('closed', () => {
    floatingWindow = null
  })

  return floatingWindow
}

/** 是否已创建且未销毁。 */
export function floatingWindowExists(): boolean {
  return Boolean(floatingWindow && !floatingWindow.isDestroyed())
}

/** 当前是否可见。 */
export function floatingWindowVisible(): boolean {
  return Boolean(floatingWindow && !floatingWindow.isDestroyed() && floatingWindow.isVisible())
}

/** 显示并聚焦。 */
export function showFloatingWindow(): void {
  const window = createFloatingWindow()
  if (alwaysOnTop) {
    window.setAlwaysOnTop(true, 'floating')
  }
  window.setOpacity(opacity)
  applyIgnoreMouseEvents(window)
  window.show()
  window.focus()
}

/** 隐藏（不销毁）。 */
export function hideFloatingWindow(): void {
  if (floatingWindowExists()) {
    floatingWindow!.hide()
  }
}

/** 切换可见性，返回切换后的真实状态。 */
export function toggleFloatingWindow(): { visible: boolean } {
  const action = nextToggleAction({
    exists: floatingWindowExists(),
    visible: floatingWindowVisible(),
  })
  if (action.action === 'hide') {
    hideFloatingWindow()
  } else {
    showFloatingWindow()
  }
  return { visible: floatingWindowVisible() }
}

/** 设置置顶。 */
export function setFloatingAlwaysOnTop(value: boolean): void {
  alwaysOnTop = value
  if (floatingWindowExists()) {
    floatingWindow!.setAlwaysOnTop(value, value ? 'floating' : 'normal')
  }
}

/** 设置不透明度（0.6–1.0，越界夹取）。 */
export function setFloatingOpacity(value: number): number {
  const clamped = clampOpacity(Number.isFinite(value) ? value : FLOATING_OPACITY_DEFAULT)
  opacity = clamped
  if (floatingWindowExists()) {
    floatingWindow!.setOpacity(clamped)
  }
  return clamped
}

/**
 * TASK-092：设置悬浮窗点击穿透（`setIgnoreMouseEvents`）。仅作用于悬浮窗、不作用于主窗口；
 * `ignore=false` 恢复鼠标交互。窗口尚未创建时只记录状态，创建/显示时套用（返回是否已作用）。
 */
export function setFloatingIgnoreMouseEvents(ignore: boolean): boolean {
  ignoreMouseEvents = ignore
  if (!floatingWindowExists()) {
    return false
  }
  applyIgnoreMouseEvents(floatingWindow!)
  return true
}

function applyIgnoreMouseEvents(window: BrowserWindow): void {
  window.setIgnoreMouseEvents(ignoreMouseEvents)
}

/** 应用退出前销毁悬浮窗（避免残留窗口）。 */
export function destroyFloatingWindow(): void {
  if (!floatingWindowExists()) {
    floatingWindow = null
    return
  }
  const window = floatingWindow!
  floatingWindow = null
  // 移除 close 拦截，直接销毁
  window.removeAllListeners('close')
  if (!window.isDestroyed()) {
    window.destroy()
  }
}

/** 测试/诊断用：当前状态快照。 */
export function floatingWindowState(): {
  exists: boolean
  visible: boolean
  alwaysOnTop: boolean
  opacity: number
  ignoreMouseEvents: boolean
} {
  return {
    exists: floatingWindowExists(),
    visible: floatingWindowVisible(),
    alwaysOnTop,
    opacity,
    ignoreMouseEvents,
  }
}

/** 悬浮窗偏好（来自设置项 `ui.floating.*`）。 */
export interface FloatingPreferences {
  opacity: number
  alwaysOnTop: boolean
}

/**
 * 应用悬浮窗偏好（TASK-051）。
 *
 * 窗口**未创建**时只记录到模块状态，等 `createFloatingWindow()` 时套用——
 * 这样"启动时按设置恢复"与"运行中修改"共用同一路径。
 */
export function applyFloatingPreferences(prefs: Partial<FloatingPreferences>): {
  opacity: number
  alwaysOnTop: boolean
  applied: boolean
} {
  if (typeof prefs.alwaysOnTop === 'boolean') {
    alwaysOnTop = prefs.alwaysOnTop
  }
  if (typeof prefs.opacity === 'number') {
    opacity = Math.min(
      FLOATING_OPACITY_MAX,
      Math.max(FLOATING_OPACITY_MIN, Number.isFinite(prefs.opacity) ? prefs.opacity : FLOATING_OPACITY_DEFAULT),
    )
  }
  const exists = floatingWindowExists()
  if (exists) {
    floatingWindow!.setOpacity(opacity)
    floatingWindow!.setAlwaysOnTop(alwaysOnTop, alwaysOnTop ? 'floating' : 'normal')
  }
  return { opacity, alwaysOnTop, applied: exists }
}
