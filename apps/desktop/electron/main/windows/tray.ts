/**
 * 系统托盘（TASK-047）。
 *
 * 设计：
 * - 单实例：模块级持有唯一 `Tray`，重复创建会被复用；
 * - 菜单只含"显示主窗口 / 显示悬浮窗 / 退出"——**不含任何隐藏或伪装能力**（红线）；
 * - "退出"走应用标准退出流程（`app.quit()`），而不是仅关窗；
 * - 退出前 `destroy()`，避免托盘区残留"幽灵图标"。
 */

import { Menu, Tray, app, nativeImage } from 'electron'
import { existsSync } from 'node:fs'
import { join } from 'node:path'

import { showFloatingWindow } from './floating-window'
import { focusMainWindow } from './main-window'
import { TRAY_MENU_ITEMS, TRAY_TOOLTIP, shouldCreateTray, type TrayMenuItemId } from './tray-menu'

let tray: Tray | null = null

/** 托盘图标路径：开发态取 `resources/`，打包后取 `process.resourcesPath`。 */
function trayIconPath(): string {
  const candidates = [
    join(process.resourcesPath ?? '', 'tray.png'),
    join(__dirname, '../../resources/tray.png'),
    join(app.getAppPath(), 'resources/tray.png'),
  ]
  for (const candidate of candidates) {
    if (candidate && existsSync(candidate)) {
      return candidate
    }
  }
  return candidates[candidates.length - 1]
}

function runMenuItem(id: TrayMenuItemId): void {
  if (id === 'show-main') {
    focusMainWindow()
    return
  }
  if (id === 'show-floating') {
    showFloatingWindow()
    return
  }
  // 退出：走完整退出流程（before-quit 会注销快捷键、销毁悬浮窗、优雅关闭后端）
  app.quit()
}

/**
 * 创建托盘（若已存在则复用）。
 *
 * @param settingsEnabled `tray.enabled` 原始字符串；`false` 时不创建
 * @returns 是否最终存在托盘
 */
export function createTray(settingsEnabled?: string | null): boolean {
  if (!shouldCreateTray(settingsEnabled)) {
    destroyTray()
    return false
  }
  if (tray && !tray.isDestroyed()) {
    return true
  }

  let image = nativeImage.createFromPath(trayIconPath())
  if (image.isEmpty()) {
    // 图标缺失不应导致托盘不可用：退化为 1×1 透明图，功能仍可用
    image = nativeImage.createEmpty()
  }

  tray = new Tray(image)
  tray.setToolTip(TRAY_TOOLTIP)
  tray.setContextMenu(Menu.buildFromTemplate(buildMenuTemplate()))
  // Windows 约定：单击托盘图标显示/聚焦主窗口
  tray.on('click', () => runMenuItem('show-main'))

  return true
}

/** 托盘是否已创建。 */
export function trayExists(): boolean {
  return Boolean(tray && !tray.isDestroyed())
}

/** 销毁托盘（退出前调用，避免残留图标）。 */
export function destroyTray(): void {
  if (!tray) {
    return
  }
  const instance = tray
  tray = null
  if (!instance.isDestroyed()) {
    instance.destroy()
  }
}

/** 测试/诊断：菜单快照。 */
export function trayMenuSnapshot(): Array<{ id: string; label: string }> {
  return TRAY_MENU_ITEMS.map((item) => ({ id: item.id, label: item.label }))
}

/** 把菜单项定义转成 Electron 模板（含分隔线）。 */
function buildMenuTemplate(): Electron.MenuItemConstructorOptions[] {
  const template: Electron.MenuItemConstructorOptions[] = []
  for (const item of TRAY_MENU_ITEMS) {
    if (item.separatorBefore) {
      template.push({ type: 'separator' })
    }
    template.push({
      id: item.id,
      label: item.label,
      type: 'normal',
      click: () => runMenuItem(item.id),
    })
  }
  return template
}

/**
 * E2E 诊断钩子（仅 `ICP_E2E=1` 时挂载）。
 *
 * 原因：Electron 没有公开"枚举托盘"的 API，E2E 无法从外部断言托盘状态。
 * 这里只在测试环境暴露只读快照，**不进入产品运行时行为**。
 */
export function installTrayProbe(): void {
  if (process.env.ICP_E2E !== '1') {
    return
  }
  const globalAny = globalThis as unknown as {
    __icpTrayProbe?: () => { exists: boolean; tooltip: string; labels: string[] }
  }
  globalAny.__icpTrayProbe = () => ({
    exists: trayExists(),
    tooltip: TRAY_TOOLTIP,
    labels: TRAY_MENU_ITEMS.map((item) => item.label),
  })
}

/**
 * E2E 诊断钩子：广播一次后端状态事件（仅 `ICP_E2E=1`）。
 *
 * 用途：E2E 无法真的让 JVM 崩溃（会影响其它用例），但需要验证
 * "状态事件 → 全局横幅"这条真实链路，因此提供受限的模拟入口。
 */
export function installBackendStatusProbe(send: (status: string, message?: string) => void): void {
  if (process.env.ICP_E2E !== '1') {
    return
  }
  const globalAny = globalThis as unknown as {
    __icpEmitBackendStatus?: (status: string, message?: string) => void
  }
  globalAny.__icpEmitBackendStatus = send
}