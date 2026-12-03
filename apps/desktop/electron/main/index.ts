import { app, dialog, session, shell } from 'electron'
import log from 'electron-log/main'
import { join } from 'node:path'

import { APP_DATA_DIR_NAME, APP_DATA_DIR_NAME_DEV } from '@interview-copilot/shared'

import { BackendManager } from './backend/backend-client'
import { resolveJavaPaths } from './backend/java-process'
import { destroyFloatingWindow } from './windows/floating-window'
import { registerIpcHandlers } from './ipc'
import { applyContentSecurityPolicy } from './security/csp'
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
    registerIpcHandlers(backend)
    createMainWindow()

    log.info(`javaBin=${paths.javaBin}`)
    log.info(`jarPath=${paths.jarPath}`)

    await backend.start()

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
