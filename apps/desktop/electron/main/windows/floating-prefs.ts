/**
 * 悬浮窗偏好解析（TASK-051，纯函数）。
 *
 * 把"设置字符串 → 合法透明度/置顶"的规则集中在这里：
 * 主进程启动恢复与 IPC 变更共用同一套边界，避免两处 clamp 值不一致。
 */

import {
  FLOATING_OPACITY_DEFAULT,
  FLOATING_OPACITY_MAX,
  FLOATING_OPACITY_MIN,
} from '@interview-copilot/shared'

export interface FloatingPreference {
  opacity: number
  alwaysOnTop: boolean
}

/** 把任意数值夹到 0.6–1.0；非法值回退默认（NaN → 默认，±Infinity → 边界）。 */
export function clampOpacity(value: number): number {
  if (Number.isNaN(value)) {
    return FLOATING_OPACITY_DEFAULT
  }
  return Math.min(FLOATING_OPACITY_MAX, Math.max(FLOATING_OPACITY_MIN, value))
}

/**
 * 从设置映射解析悬浮窗偏好。
 *
 * 规则：
 * - 透明度缺失/非法 → 默认 0.92；越界 → clamp；
 * - 置顶只有明确 `'false'` 才算关闭（与 `shouldCreateTray` 同款"保守默认"）。
 */
export function floatingPreferenceDefaults(settings: Record<string, string>): FloatingPreference {
  const rawOpacity = Number(settings['ui.floating.opacity'])
  const opacity = Number.isFinite(rawOpacity)
    ? clampOpacity(rawOpacity)
    : FLOATING_OPACITY_DEFAULT
  const alwaysOnTop = settings['ui.floating.alwaysOnTop'] !== 'false'
  return { opacity, alwaysOnTop }
}
