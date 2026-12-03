/**
 * 启动画面（TASK-052）。
 *
 * 目的：后端启动需要几秒，期间不能给用户一个**空白窗口**。
 * 约束：
 * - 只加载**本地** `splash.html`，CSP 禁止任何远程资源（脚本/字体/图片/连接）；
 * - 无边框、不可缩放、居中、置顶于主窗口之上；
 * - 后端 READY 或失败（展示错误）后关闭，之后才显示主窗口。
 */

import { BrowserWindow } from 'electron'
import { join } from 'node:path'

let splashWindow: BrowserWindow | null = null

/** 创建并显示启动画面。 */
export function showSplash(): BrowserWindow {
  if (splashWindow && !splashWindow.isDestroyed()) {
    return splashWindow
  }

  splashWindow = new BrowserWindow({
    width: 420,
    height: 220,
    show: false,
    frame: false,
    resizable: false,
    movable: true,
    minimizable: false,
    maximizable: false,
    fullscreenable: false,
    skipTaskbar: true,
    center: true,
    backgroundColor: '#0f1115',
    title: 'Interview Copilot',
    webPreferences: {
      // 启动画面不需要任何脚本能力：关闭 node 集成与 preload
      nodeIntegration: false,
      contextIsolation: true,
      sandbox: true,
      preload: undefined,
      webviewTag: false,
    },
  })

  void splashWindow.loadFile(join(__dirname, 'splash.html'))
  splashWindow.once('ready-to-show', () => {
    splashWindow?.show()
  })

  splashWindow.on('closed', () => {
    splashWindow = null
  })

  return splashWindow
}

/** 关闭启动画面（幂等）。 */
export function closeSplash(): void {
  if (!splashWindow || splashWindow.isDestroyed()) {
    splashWindow = null
    return
  }
  const window = splashWindow
  splashWindow = null
  window.destroy()
}

/** 启动画面是否存在（测试/诊断）。 */
export function splashExists(): boolean {
  return Boolean(splashWindow && !splashWindow.isDestroyed())
}
