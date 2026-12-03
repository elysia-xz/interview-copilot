import { BrowserWindow, screen, shell } from 'electron'
import { join } from 'node:path'

import { IPC, MAIN_WINDOW_MIN_HEIGHT, MAIN_WINDOW_MIN_WIDTH } from '@interview-copilot/shared'

import {
  createWindowStateSaver,
  loadWindowState,
  sanitizeState,
  type WindowState,
} from '../store/window-state'

let mainWindow: BrowserWindow | null = null

const isDev = !process.env.NODE_ENV || process.env.NODE_ENV === 'development'

/** 创建（或复用）主窗口：1280×820、最小 1024×680、frameless、安全 webPreferences。 */
export function createMainWindow(): BrowserWindow {
  if (mainWindow && !mainWindow.isDestroyed()) {
    return mainWindow
  }

  const saved = sanitizeState(
    loadWindowState(),
    screen.getAllDisplays().map((display) => display.workArea)
  )
  const saveState = createWindowStateSaver()

  mainWindow = new BrowserWindow({
    width: saved.width,
    height: saved.height,
    x: saved.x,
    y: saved.y,
    minWidth: MAIN_WINDOW_MIN_WIDTH,
    minHeight: MAIN_WINDOW_MIN_HEIGHT,
    show: false,
    frame: false,
    backgroundColor: '#0f1115',
    title: 'Interview Copilot',
    webPreferences: {
      preload: join(__dirname, '../preload/index.js'),
      contextIsolation: true,
      nodeIntegration: false,
      sandbox: true,
      webviewTag: false,
      webSecurity: true,
      // 悬浮窗/流式渲染需要持续帧；主窗口保持一致取值
      backgroundThrottling: false,
      devTools: isDev,
    },
  })

  if (saved.isMaximized) {
    mainWindow.maximize()
  }

  mainWindow.once('ready-to-show', () => {
    mainWindow?.show()
  })

  const persist = (): void => {
    if (!mainWindow || mainWindow.isDestroyed()) {
      return
    }
    const bounds = mainWindow.getNormalBounds()
    const state: WindowState = {
      width: bounds.width,
      height: bounds.height,
      x: bounds.x,
      y: bounds.y,
      isMaximized: mainWindow.isMaximized(),
    }
    saveState(state)
  }

  mainWindow.on('resize', persist)
  mainWindow.on('move', persist)
  mainWindow.on('maximize', persist)
  mainWindow.on('unmaximize', persist)
  mainWindow.on('close', persist)
  // TASK-052：最大化/还原状态变化时通知渲染层，保证标题栏图标同步
  const notifyMaximized = (): void => {
    if (!mainWindow || mainWindow.isDestroyed()) {
      return
    }
    mainWindow.webContents.send(IPC.windowMaximizedEvent, {
      maximized: mainWindow.isMaximized(),
    })
  }
  mainWindow.on('maximize', notifyMaximized)
  mainWindow.on('unmaximize', notifyMaximized)
  mainWindow.on('closed', () => {
    mainWindow = null
  })

  // 外链一律走系统浏览器（由 navigation.ts 统一拦截，这里只做兜底）
  mainWindow.webContents.setWindowOpenHandler(({ url }) => {
    if (url.startsWith('https://') || url.startsWith('http://')) {
      void shell.openExternal(url)
    }
    return { action: 'deny' }
  })

  const devUrl = process.env.ELECTRON_RENDERER_URL
  if (isDev && devUrl) {
    void mainWindow.loadURL(devUrl)
  } else {
    void mainWindow.loadFile(join(__dirname, '../renderer/index.html'))
  }

  return mainWindow
}

/** 获取主窗口（可能为 null）。 */
export function getMainWindow(): BrowserWindow | null {
  return mainWindow && !mainWindow.isDestroyed() ? mainWindow : null
}

/** 显示并聚焦主窗口（单实例二次启动、托盘点击、悬浮窗跳转使用）。 */
export function focusMainWindow(): BrowserWindow {
  const window = getMainWindow() ?? createMainWindow()
  if (window.isMinimized()) {
    window.restore()
  }
  window.show()
  window.focus()
  return window
}
