import { app, session } from 'electron'

import { APP_DATA_DIR_NAME, APP_DATA_DIR_NAME_DEV } from '@interview-copilot/shared'

import { registerIpcHandlers } from './ipc'
import { applyContentSecurityPolicy } from './security/csp'
import { createMainWindow, focusMainWindow } from './windows/main-window'

const isDev = !app.isPackaged

/**
 * 主进程入口（TASK-009）。
 *
 * 顺序：数据目录 → 单实例锁 → CSP → IPC → 主窗口。
 * 后端进程托管（启动/健康检查/退出）在 TASK-011 接入。
 */

// 1) 数据目录：生产 %APPDATA%\InterviewCopilot，开发 %APPDATA%\InterviewCopilot-dev
app.setPath(
  'userData',
  `${app.getPath('appData')}\\${isDev ? APP_DATA_DIR_NAME_DEV : APP_DATA_DIR_NAME}`
)

// 2) 单实例锁：第二次启动只聚焦已有窗口
const gotLock = app.requestSingleInstanceLock()
if (!gotLock) {
  app.quit()
} else {
  app.on('second-instance', () => {
    focusMainWindow()
  })

  app.whenReady().then(() => {
    applyContentSecurityPolicy(session.defaultSession, isDev)
    registerIpcHandlers()
    createMainWindow()

    app.on('activate', () => {
      // Windows 上通常不触发，保留以兼容未来平台
      if (app.isReady()) {
        focusMainWindow()
      }
    })
  })

  app.on('window-all-closed', () => {
    // V0.1：关闭主窗口即退出应用（TASK-011 会补充后端优雅退出）
    if (process.platform !== 'darwin') {
      app.quit()
    }
  })
}
