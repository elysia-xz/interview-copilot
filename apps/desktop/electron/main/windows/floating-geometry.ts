/**
 * 悬浮窗几何计算（TASK-043，纯函数，便于单测）。
 *
 * 与 Electron API 解耦：主进程只负责把结果套用到 BrowserWindow，
 * 这里负责"尺寸 clamp / 越界校正 / 默认位置"。
 */

import {
  FLOATING_WINDOW_HEIGHT,
  FLOATING_WINDOW_MAX_HEIGHT,
  FLOATING_WINDOW_MAX_WIDTH,
  FLOATING_WINDOW_MIN_HEIGHT,
  FLOATING_WINDOW_MIN_WIDTH,
  FLOATING_WINDOW_WIDTH,
} from '@interview-copilot/shared'

export interface FloatingBounds {
  width: number
  height: number
  x?: number
  y?: number
}

export interface WorkArea {
  x: number
  y: number
  width: number
  height: number
}

/** 至少要有这么多像素在屏幕内，才算"可见"。 */
const MIN_VISIBLE = 80

/** 把宽高夹到允许区间（并取整）。 */
export function clampSize(bounds: FloatingBounds): { width: number; height: number } {
  const width = Math.round(
    Math.min(FLOATING_WINDOW_MAX_WIDTH, Math.max(FLOATING_WINDOW_MIN_WIDTH, bounds.width)),
  )
  const height = Math.round(
    Math.min(FLOATING_WINDOW_MAX_HEIGHT, Math.max(FLOATING_WINDOW_MIN_HEIGHT, bounds.height)),
  )
  return { width, height }
}

/** 默认位置：主屏右下角，留 24 px 边距。 */
export function defaultPosition(
  workArea: WorkArea,
  size: { width: number; height: number },
): { x: number; y: number } {
  return {
    x: Math.round(workArea.x + workArea.width - size.width - 24),
    y: Math.round(workArea.y + workArea.height - size.height - 24),
  }
}

/**
 * 校正几何：
 * 1. 宽高先 clamp；
 * 2. 坐标越界（窗口几乎完全在屏幕外）时丢弃坐标，交由调用方用默认位置。
 */
export function sanitizeFloating(
  bounds: FloatingBounds,
  workAreas: WorkArea[],
): FloatingBounds {
  const size = clampSize(bounds)
  const next: FloatingBounds = { ...size }

  if (bounds.x === undefined || bounds.y === undefined || workAreas.length === 0) {
    return next
  }

  const x = Math.round(bounds.x)
  const y = Math.round(bounds.y)
  const visible = workAreas.some(
    (area) =>
      x + MIN_VISIBLE < area.x + area.width &&
      x + size.width > area.x + MIN_VISIBLE &&
      y + MIN_VISIBLE < area.y + area.height &&
      y + size.height > area.y + MIN_VISIBLE,
  )
  if (visible) {
    next.x = x
    next.y = y
  }
  return next
}

/** 默认几何（首次显示时使用）。 */
export function defaultFloatingBounds(workArea: WorkArea): Required<FloatingBounds> {
  const size = clampSize({ width: FLOATING_WINDOW_WIDTH, height: FLOATING_WINDOW_HEIGHT })
  const position = defaultPosition(workArea, size)
  return { width: size.width, height: size.height, x: position.x, y: position.y }
}

/**
 * 切换可见性（纯状态机）：返回目标可见状态与下一步动作。
 *
 * - 未创建 → 创建并显示；
 * - 已显示 → 隐藏；
 * - 已隐藏 → 显示。
 */
export type ToggleAction = 'create-and-show' | 'show' | 'hide'

export function nextToggleAction(state: {
  exists: boolean
  visible: boolean
}): { action: ToggleAction; visible: boolean } {
  if (!state.exists) {
    return { action: 'create-and-show', visible: true }
  }
  if (state.visible) {
    return { action: 'hide', visible: false }
  }
  return { action: 'show', visible: true }
}
