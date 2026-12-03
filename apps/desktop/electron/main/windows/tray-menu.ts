/**
 * 托盘菜单逻辑（TASK-047，纯函数部分）。
 *
 * 与 Electron `Tray`/`Menu` 解耦：这里只定义**菜单项与启用规则**，
 * 便于单测断言"菜单里绝不出现隐藏/隐身类功能"等红线约束。
 */

import type { ShortcutAction } from '@interview-copilot/shared'

/** 托盘菜单项标识。 */
export type TrayMenuItemId = 'show-main' | 'show-floating' | 'quit'

export interface TrayMenuItem {
  id: TrayMenuItemId
  label: string
  /** 分隔线插在该项之前。 */
  separatorBefore?: boolean
}

/**
 * 菜单模板（顺序固定：显示主窗口 / 显示悬浮窗 / 分隔 / 退出）。
 *
 * **红线**：菜单只提供"显示"与"退出"，不提供任何"隐藏/隐身/伪装"能力
 * （基线 R-04/R-05）。
 */
export const TRAY_MENU_ITEMS: TrayMenuItem[] = [
  { id: 'show-main', label: '显示主窗口' },
  { id: 'show-floating', label: '显示悬浮窗' },
  { id: 'quit', label: '退出', separatorBefore: true },
]

/** 托盘悬停提示。 */
export const TRAY_TOOLTIP = 'Interview Copilot — AI 辅助'

/**
 * 是否应创建托盘。
 *
 * 规则：设置缺失/非法时**默认启用**（用户不会因为读不到设置而失去托盘入口）。
 */
export function shouldCreateTray(settingValue: string | undefined | null): boolean {
  if (settingValue == null || settingValue === '') {
    return true
  }
  return settingValue !== 'false'
}

/**
 * 点击托盘图标的行为。
 *
 * Windows 约定：单击显示/聚焦主窗口（与菜单第一项一致）。
 */
export function trayClickAction(): TrayMenuItemId {
  return 'show-main'
}

/** 托盘菜单是否包含禁用词（用于回归断言，避免将来误加"隐身"类入口）。 */
export function containsForbiddenTrayEntry(labels: string[]): boolean {
  const forbidden = ['隐藏', '隐身', '伪装', '防截屏', '不被检测', '规避']
  return labels.some((label) => forbidden.some((word) => label.includes(word)))
}

/** 菜单项 → 动作名（便于与快捷键动作区分命名空间）。 */
export function trayActionOf(id: TrayMenuItemId): TrayMenuItemId | ShortcutAction {
  return id
}
