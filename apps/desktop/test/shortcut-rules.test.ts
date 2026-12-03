import { describe, expect, it } from 'vitest'

import {
  SHORTCUT_DEFAULTS,
  effectOf,
  isKnownAction,
  normalizeAccelerator,
  outcomeFromRegister,
  validateAccelerator,
} from '../electron/main/shortcut-rules'

/**
 * UT-SHORT-001：accelerator 校验、注册结果结构、动作映射（TASK-045）。
 */

describe('UT-SHORT-001 默认值与动作映射', () => {
  it('默认快捷键与基线一致', () => {
    expect(SHORTCUT_DEFAULTS.toggle_floating).toBe('CommandOrControl+Shift+Space')
    expect(SHORTCUT_DEFAULTS.quick_send).toBe('CommandOrControl+Shift+Enter')
  })

  it('动作映射到不同效果', () => {
    expect(effectOf('toggle_floating')).toBe('toggle-floating')
    expect(effectOf('quick_send')).toBe('focus-quick-send')
  })

  it('已知动作判定', () => {
    expect(isKnownAction('toggle_floating')).toBe(true)
    expect(isKnownAction('quick_send')).toBe(true)
    expect(isKnownAction('unknown_action')).toBe(false)
    expect(isKnownAction('')).toBe(false)
  })
})

describe('UT-SHORT-001 accelerator 校验', () => {
  it('接受默认快捷键', () => {
    expect(validateAccelerator('CommandOrControl+Shift+Space').valid).toBe(true)
    expect(validateAccelerator('CommandOrControl+Shift+Enter').valid).toBe(true)
  })

  it('接受常见变体（大小写不敏感、Ctrl/Cmd）', () => {
    expect(validateAccelerator('ctrl+shift+k').valid).toBe(true)
    expect(validateAccelerator('Cmd+Alt+F5').valid).toBe(true)
    expect(validateAccelerator('Super+9').valid).toBe(true)
  })

  it('拒绝空串', () => {
    const result = validateAccelerator('')
    expect(result.valid).toBe(false)
    expect(result.reason).toContain('不能为空')
  })

  it('拒绝只有修饰键', () => {
    const result = validateAccelerator('Ctrl+Shift')
    expect(result.valid).toBe(false)
    expect(result.reason).toContain('不支持的按键')
  })

  it('拒绝没有修饰键', () => {
    const result = validateAccelerator('Space')
    expect(result.valid).toBe(false)
    expect(result.reason).toContain('至少需要一个修饰键')
  })

  it('拒绝未知修饰键', () => {
    const result = validateAccelerator('Hyper+Space')
    expect(result.valid).toBe(false)
    expect(result.reason).toContain('不支持的修饰键')
  })

  it('拒绝重复修饰键', () => {
    const result = validateAccelerator('Ctrl+Ctrl+Space')
    expect(result.valid).toBe(false)
    expect(result.reason).toContain('重复')
  })

  it('拒绝空片段（双加号）', () => {
    const result = validateAccelerator('Ctrl++Space')
    expect(result.valid).toBe(false)
    expect(result.reason).toContain('空片段')
  })

  it('拒绝多主键', () => {
    const result = validateAccelerator('Ctrl+Shift+Space+Enter')
    expect(result.valid).toBe(false)
  })

  it('拒绝不支持的按键名', () => {
    const result = validateAccelerator('Ctrl+Woof')
    expect(result.valid).toBe(false)
    expect(result.reason).toContain('不支持的按键')
  })
})

describe('UT-SHORT-001 规范化与注册结果', () => {
  it('normalize 去掉空白片段', () => {
    expect(normalizeAccelerator(' Ctrl + Shift + Space ')).toBe('Ctrl+Shift+Space')
    expect(normalizeAccelerator('Ctrl++Space')).toBe('Ctrl+Space')
  })

  it('注册成功 → {ok:true}', () => {
    expect(outcomeFromRegister('Ctrl+Shift+Space', true)).toEqual({ ok: true })
  })

  it('注册冲突 → 带 conflict 字段', () => {
    const outcome = outcomeFromRegister('Ctrl+Shift+Space', false)
    expect(outcome).toEqual({ ok: false, reason: 'conflict', conflict: 'Ctrl+Shift+Space' })
  })

  it('非法 accelerator 优先报 invalid（即使 register 返回 false）', () => {
    const outcome = outcomeFromRegister('Space', false)
    expect(outcome.ok).toBe(false)
    expect(outcome).toMatchObject({ reason: 'invalid' })
  })
})
