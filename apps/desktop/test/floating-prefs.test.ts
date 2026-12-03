import { describe, expect, it } from 'vitest'

import { clampOpacity, floatingPreferenceDefaults } from '../electron/main/windows/floating-prefs'

/**
 * UT-WIN-002：透明度 clamp / 置顶作用域 / 未创建窗口防御（TASK-051）。
 *
 * 纯函数部分在 vitest 中验证；真实窗口行为由 E2E-FLOAT-003 覆盖。
 */

describe('UT-WIN-002 透明度 clamp', () => {
  it('区间内原样返回', () => {
    expect(clampOpacity(0.8)).toBe(0.8)
    expect(clampOpacity(0.6)).toBe(0.6)
    expect(clampOpacity(1)).toBe(1)
  })

  it('低于下限 clamp 到 0.6', () => {
    expect(clampOpacity(0.5)).toBe(0.6)
    expect(clampOpacity(0)).toBe(0.6)
    expect(clampOpacity(-1)).toBe(0.6)
  })

  it('高于上限 clamp 到 1.0', () => {
    expect(clampOpacity(1.5)).toBe(1)
    expect(clampOpacity(100)).toBe(1)
  })

  it('非法数值回退默认值', () => {
    expect(clampOpacity(Number.NaN)).toBe(0.92)
    expect(clampOpacity(Number.POSITIVE_INFINITY)).toBe(1)
  })
})

describe('UT-WIN-002 设置解析', () => {
  it('缺省时使用默认（0.92 / 置顶开）', () => {
    expect(floatingPreferenceDefaults({})).toEqual({ opacity: 0.92, alwaysOnTop: true })
  })

  it('读取合法设置值', () => {
    expect(
      floatingPreferenceDefaults({ 'ui.floating.opacity': '0.75', 'ui.floating.alwaysOnTop': 'false' }),
    ).toEqual({ opacity: 0.75, alwaysOnTop: false })
  })

  it('非法透明度回退默认，非法置顶按 true', () => {
    expect(
      floatingPreferenceDefaults({ 'ui.floating.opacity': 'abc', 'ui.floating.alwaysOnTop': 'x' }),
    ).toEqual({ opacity: 0.92, alwaysOnTop: true })
  })

  it('越界透明度被 clamp', () => {
    expect(floatingPreferenceDefaults({ 'ui.floating.opacity': '0.1' }).opacity).toBe(0.6)
    expect(floatingPreferenceDefaults({ 'ui.floating.opacity': '9' }).opacity).toBe(1)
  })
})
