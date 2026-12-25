import { app, dialog, session, shell } from 'electron'
import log from 'electron-log/main'
import { join } from 'node:path'

import { APP_DATA_DIR_NAME, APP_DATA_DIR_NAME_DEV } from '@interview-copilot/shared'

import { BackendManager } from './backend/backend-client'
import { resolveJavaPaths } from './backend/java-process'
import { IPC } from '@interview-copilot/shared'
import { BrowserWindow } from 'electron'

import { destroyFloatingWindow } from './windows/floating-window'
import { createTray, destroyTray, installBackendStatusProbe, installTrayProbe } from './windows/tray'
import { applyFloatingPreferences } from './windows/floating-window'
import { closeSplash, showSplash } from './windows/splash-window'
import { floatingPreferenceDefaults } from './windows/floating-prefs'
import { applyNativeTheme } from './windows/native-theme'
import { applyShortcutSettings, disposeShortcuts } from './shortcut-manager'
import { registerIpcHandlers } from './ipc'
import { registerShortcutIpc } from './ipc/shortcut'
import { applyContentSecurityPolicy } from './security/csp'
import { installMediaPermissionHandlers } from './security/media-permission'
import { createMainWindow, focusMainWindow } from './windows/main-window'

const isDev = !app.isPackaged

/**
 * 主进程入口（TASK-011）。
 *
 * 启动：单实例锁 → 数据目录 → 日志 → CSP → IPC → 主窗口（立即展示加载态）
 *       → 后端托管（端口/令牌/spawn/健康检查）。
 * 退出：before-quit 拦截 → 优雅关闭后端（shutdown → ≤5s → taskkill）→ app.exit。
 */

// 1) 数据目录
// 默认放在 %APPDATA%；若显式提供 ICP_DATA_DIR 则使用它 ——
// 供 E2E 用临时目录隔离测试数据，也便于将来做"便携模式"。未设置时行为完全不变。
const dataDirOverride = process.env.ICP_DATA_DIR?.trim()
const userDataDir =
  dataDirOverride && dataDirOverride.length > 0
    ? dataDirOverride
    : join(app.getPath('appData'), isDev ? APP_DATA_DIR_NAME_DEV : APP_DATA_DIR_NAME)
app.setPath('userData', userDataDir)

// 2) 主进程日志
log.transports.file.resolvePathFn = () => join(userDataDir, 'logs', 'main.log')
log.transports.file.level = 'info'
log.initialize()
log.info(`main starting (dev=${isDev}, userData=${userDataDir})`)

const gotLock = app.requestSingleInstanceLock()
if (!gotLock) {
  app.quit()
} else {
  const paths = resolveJavaPaths({
    isPackaged: app.isPackaged,
    resourcesPath: process.resourcesPath,
    appPath: app.getAppPath(),
    userDataDir,
  })
  const backend = new BackendManager(paths, isDev)

  app.on('second-instance', () => {
    focusMainWindow()
  })

  app.whenReady().then(async () => {
    applyContentSecurityPolicy(session.defaultSession, isDev)
    // TASK-086：仅放行自身源 + 纯音频的 media 权限（麦克风）；其余权限一律拒绝
    installMediaPermissionHandlers(session.defaultSession, isDev)
    registerIpcHandlers(backend)
    registerShortcutIpc()
    // TASK-052：先显示本地启动画面，避免后端启动期间出现空白窗口
    showSplash()
    const mainWindow = createMainWindow()
    log.info(`javaBin=${paths.javaBin}`)
    log.info(`jarPath=${paths.jarPath}`)

    await backend.start()

    // 后端就绪或失败后关闭启动画面并显示主窗口
    closeSplash()
    if (!mainWindow.isDestroyed() && !mainWindow.isVisible()) {
      mainWindow.show()
    }

    if (backend.getStatus() === 'FAILED') {
      const message = backend.getEndpoint().message ?? '本地服务启动失败'
      log.error(`backend failed: ${message}`)
      const window = focusMainWindow()
      void dialog
        .showMessageBox(window, {
          type: 'error',
          title: '本地服务启动失败',
          message,
          detail: `日志目录：${paths.logDir}`,
          buttons: ['打开日志目录', '关闭'],
          defaultId: 0,
          cancelId: 1,
        })
        .then((result) => {
          if (result.response === 0) {
            void shell.openPath(paths.logDir)
          }
        })
    } else {
      log.info(`backend ready on port ${backend.getEndpoint().apiBase}`)
      // 托盘依赖后端设置（tray.enabled），放在 READY 之后创建（TASK-047）
      // 已合并到 applyStartupSettings（TASK-051）
      void applyStartupSettings(backend)
      installTrayProbe()
      installBackendStatusProbe((status, message) => {
        for (const window of BrowserWindow.getAllWindows()) {
          if (!window.isDestroyed()) {
            window.webContents.send(IPC.backendStatusEvent, { status, message })
          }
        }
      })
      // 快捷键需要 app ready 且设置已可从后端读取；失败不阻塞启动（TASK-045）
      void registerShortcutsFromSettings(backend)
    }
  })

  app.on('window-all-closed', () => {
    if (process.platform !== 'darwin') {
      app.quit()
    }
  })

  // 3) 优雅退出：只处理一次，避免重复弹窗/卡死
  let quitting = false
  app.on('before-quit', (event) => {
    // 先注销全局快捷键，避免退出后组合键仍被占用（TASK-045）
    disposeShortcuts()
    // 销毁托盘，避免退出后残留图标（TASK-047）
    destroyTray()
    // 先销毁悬浮窗，避免退出时残留窗口/进程（TASK-043）
    destroyFloatingWindow()
    if (quitting) {
      return
    }
    event.preventDefault()
    quitting = true
    log.info('before-quit: stopping backend')
    void backend
      .stop()
      .catch((error) => log.error('backend stop failed', error))
      .finally(() => {
        log.info('backend stopped; exiting')
        app.exit(0)
      })
  })
}

/**
 * 从后端设置读取快捷键并注册（TASK-045）。
 *
 * 主进程只读取、不写入设置（ADR-012）；持久化由渲染层 `PUT /settings` 负责。
 * 任何失败都只记录 WARN，不阻塞应用启动。
 */
async function registerShortcutsFromSettings(backend: BackendManager): Promise<void> {
  try {
    const endpoint = backend.getEndpoint()
    const response = await fetch(`${endpoint.apiBase}/settings`, {
      headers: { 'X-ICP-Token': endpoint.token },
    })
    if (!response.ok) {
      throw new Error(`GET /settings ${response.status}`)
    }
    const envelope = (await response.json()) as { data?: Record<string, string> }
    const items = applyShortcutSettings(envelope.data ?? {})
    log.info(`shortcuts applied: ${items.map((item) => `${item.action}=${item.accelerator}(${item.registered})`).join(', ')}`)
  } catch (error) {
    log.warn(`shortcut registration skipped: ${(error as Error).message}`)
  }
}

/**
 * 读取一次设置并应用到托盘、原生主题与悬浮窗偏好（TASK-051 合并请求）。
 *
 * 之前托盘/主题各自 `GET /settings`，启动时会有 2–3 次重复请求；
 * 合并后只读一次，任何一项失败都不阻塞启动。
 */
async function applyStartupSettings(backend: BackendManager): Promise<void> {
  let settings: Record<string, string> = {}
  try {
    const endpoint = backend.getEndpoint()
    if (endpoint.apiBase) {
      const response = await fetch(`${endpoint.apiBase}/settings`, {
        headers: { 'X-ICP-Token': endpoint.token },
      })
      if (response.ok) {
        const envelope = (await response.json()) as { data?: Record<string, string> }
        settings = envelope.data ?? {}
      }
    }
  } catch (error) {
    log.warn(`settings unavailable at startup: ${(error as Error).message}`)
  }

  // 托盘（TASK-047）
  const trayCreated = createTray(settings['tray.enabled'] ?? null)
  log.info(`tray created=${trayCreated}`)

  // 原生主题（TASK-048）
  const themeSource = applyNativeTheme(settings['app.theme'])
  log.info(`nativeTheme.themeSource=${themeSource}`)

  // 悬浮窗偏好（TASK-051）：窗口尚未创建时只记录，首次显示即生效
  // 悬浮窗偏好（TASK-051）：窗口尚未创建时只记录，首次显示即生效
  const prefs = applyFloatingPreferences(floatingPreferenceDefaults(settings))
  log.info(`floating prefs: opacity=${prefs.opacity} alwaysOnTop=${prefs.alwaysOnTop}`)
}
