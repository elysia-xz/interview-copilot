import { describe, expect, it } from 'vitest'

import {
  TRAY_MENU_ITEMS,
  TRAY_TOOLTIP,
  containsForbiddenTrayEntry,
  shouldCreateTray,
  trayActionOf,
  trayClickAction,
} from '../electron/main/windows/tray-menu'

/**
 * UT-TRAY-001：菜单模板 / 启用开关 / 红线约束（TASK-047）。
 */

describe('UT-TRAY-001 菜单模板', () => {
  it('包含三项且顺序固定', () => {
    expect(TRAY_MENU_ITEMS.map((item) => item.id)).toEqual([
      'show-main',
      'show-floating',
      'quit',
    ])
  })

  it('文案符合验收要求', () => {
    expect(TRAY_MENU_ITEMS.map((item) => item.label)).toEqual([
      '显示主窗口',
      '显示悬浮窗',
      '退出',
    ])
  })

  it('退出前有分隔线，其它项没有', () => {
    expect(TRAY_MENU_ITEMS.find((item) => item.id === 'quit')?.separatorBefore).toBe(true)
    expect(TRAY_MENU_ITEMS.filter((item) => item.separatorBefore)).toHaveLength(1)
  })

  it('悬停提示含产品名与 AI 辅助标识（不伪装）', () => {
    expect(TRAY_TOOLTIP).toContain('Interview Copilot')
    expect(TRAY_TOOLTIP).toContain('AI 辅助')
  })

  it('菜单不含任何隐藏/隐身/规避类入口（红线 R-04/R-05）', () => {
    const labels = TRAY_MENU_ITEMS.map((item) => item.label)
    expect(containsForbiddenTrayEntry(labels)).toBe(false)
  })

  it('红线检测函数本身有效（防止断言空转）', () => {
    expect(containsForbiddenTrayEntry(['隐藏窗口'])).toBe(true)
    expect(containsForbiddenTrayEntry(['防截屏'])).toBe(true)
    expect(containsForbiddenTrayEntry(['显示主窗口'])).toBe(false)
  })

  it('点击图标等价于"显示主窗口"', () => {
    expect(trayClickAction()).toBe('show-main')
  })

  it('动作名保持命名空间隔离', () => {
    expect(trayActionOf('show-floating')).toBe('show-floating')
  })
})

describe('UT-TRAY-001 启用开关', () => {
  it('未设置时默认启用', () => {
    expect(shouldCreateTray(null)).toBe(true)
    expect(shouldCreateTray(undefined)).toBe(true)
    expect(shouldCreateTray('')).toBe(true)
  })

  it('"true" 启用', () => {
    expect(shouldCreateTray('true')).toBe(true)
  })

  it('"false" 不创建', () => {
    expect(shouldCreateTray('false')).toBe(false)
  })

  it('非法值按启用处理（不因脏数据丢失入口）', () => {
    expect(shouldCreateTray('maybe')).toBe(true)
    expect(shouldCreateTray('0')).toBe(true)
  })
})
