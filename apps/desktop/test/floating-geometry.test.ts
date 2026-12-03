import { describe, expect, it } from 'vitest'

import {
  clampSize,
  defaultFloatingBounds,
  defaultPosition,
  nextToggleAction,
  sanitizeFloating,
} from '../electron/main/windows/floating-geometry'

/**
 * UT-WIN-001：悬浮窗几何与切换状态机（TASK-043）。
 *
 * 这些是纯函数：不依赖 Electron 运行时，可在 vitest 中直接验证边界。
 */

const PRIMARY = { x: 0, y: 0, width: 1920, height: 1080 }

describe('UT-WIN-001 尺寸 clamp', () => {
  it('默认尺寸保持不变', () => {
    expect(clampSize({ width: 520, height: 420 })).toEqual({ width: 520, height: 420 })
  })

  it('小于最小值被抬到下限', () => {
    expect(clampSize({ width: 100, height: 100 })).toEqual({ width: 380, height: 260 })
  })

  it('大于最大值被压到上限', () => {
    expect(clampSize({ width: 5000, height: 5000 })).toEqual({ width: 900, height: 720 })
  })

  it('小数被取整', () => {
    expect(clampSize({ width: 520.7, height: 420.2 })).toEqual({ width: 521, height: 420 })
  })
})

describe('UT-WIN-001 默认位置', () => {
  it('位于工作区右下角并留 24px 边距', () => {
    const position = defaultPosition(PRIMARY, { width: 520, height: 420 })
    expect(position.x).toBe(1920 - 520 - 24)
    expect(position.y).toBe(1080 - 420 - 24)
  })

  it('多显示器（带偏移）也能算出合理位置', () => {
    const second = { x: 1920, y: 0, width: 1280, height: 1024 }
    const position = defaultPosition(second, { width: 520, height: 420 })
    expect(position.x).toBe(1920 + 1280 - 520 - 24)
    expect(position.y).toBe(1024 - 420 - 24)
  })

  it('defaultFloatingBounds 组合尺寸与位置', () => {
    expect(defaultFloatingBounds(PRIMARY)).toEqual({
      width: 520,
      height: 420,
      x: 1920 - 520 - 24,
      y: 1080 - 420 - 24,
    })
  })
})

describe('UT-WIN-001 越界校正', () => {
  it('屏幕内的坐标保留', () => {
    const result = sanitizeFloating({ width: 520, height: 420, x: 100, y: 100 }, [PRIMARY])
    expect(result.x).toBe(100)
    expect(result.y).toBe(100)
  })

  it('完全在屏幕外时丢弃坐标（回退默认位置）', () => {
    const result = sanitizeFloating(
      { width: 520, height: 420, x: -2000, y: -2000 },
      [PRIMARY],
    )
    expect(result.x).toBeUndefined()
    expect(result.y).toBeUndefined()
    expect(result.width).toBe(520)
  })

  it('部分可见时保留坐标', () => {
    const result = sanitizeFloating({ width: 520, height: 420, x: -100, y: -100 }, [PRIMARY])
    expect(result.x).toBe(-100)
  })

  it('无显示器信息时丢弃坐标但保留尺寸', () => {
    const result = sanitizeFloating({ width: 520, height: 420, x: 10, y: 10 }, [])
    expect(result.x).toBeUndefined()
    expect(result.width).toBe(520)
  })

  it('越界同时尺寸超限时两者都纠正', () => {
    const result = sanitizeFloating({ width: 5000, height: 10, x: -9999, y: -9999 }, [PRIMARY])
    expect(result.width).toBe(900)
    expect(result.height).toBe(260)
    expect(result.x).toBeUndefined()
  })

  it('第二块屏上的坐标不被误判为越界', () => {
    const second = { x: 1920, y: 0, width: 1280, height: 1024 }
    const result = sanitizeFloating({ width: 520, height: 420, x: 2000, y: 100 }, [PRIMARY, second])
    expect(result.x).toBe(2000)
  })
})

describe('UT-WIN-001 切换状态机', () => {
  it('未创建 → 创建并显示', () => {
    expect(nextToggleAction({ exists: false, visible: false })).toEqual({
      action: 'create-and-show',
      visible: true,
    })
  })

  it('已显示 → 隐藏', () => {
    expect(nextToggleAction({ exists: true, visible: true })).toEqual({
      action: 'hide',
      visible: false,
    })
  })

  it('已隐藏 → 显示', () => {
    expect(nextToggleAction({ exists: true, visible: false })).toEqual({
      action: 'show',
      visible: true,
    })
  })

  it('连续切换两次回到隐藏', () => {
    const first = nextToggleAction({ exists: true, visible: false })
    const second = nextToggleAction({ exists: true, visible: first.visible })
    expect(first.visible).toBe(true)
    expect(second.visible).toBe(false)
  })
})
