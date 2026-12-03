/**
 * 主题解析（TASK-048，纯函数）。
 *
 * 三态：`system`（跟随系统）/`light`/`dark`。
 * 把"偏好 → 实际主题"的决策抽成纯函数，便于覆盖所有组合。
 */

export type ThemePreference = 'system' | 'light' | 'dark'
export type ResolvedTheme = 'light' | 'dark'

/** 合法的偏好值（非法值一律按 system 处理，不让脏数据把界面卡死）。 */
export function isThemePreference(value: unknown): value is ThemePreference {
  return value === 'system' || value === 'light' || value === 'dark'
}

/** 规范化：非法/空值 → system。 */
export function normalizeThemePreference(value: string | null | undefined): ThemePreference {
  return isThemePreference(value) ? value : 'system'
}

/**
 * 解析实际主题。
 *
 * @param preference 用户偏好
 * @param systemPrefersDark 系统当前是否深色（`matchMedia('(prefers-color-scheme: dark)')`）
 */
export function resolveTheme(
  preference: ThemePreference,
  systemPrefersDark: boolean,
): ResolvedTheme {
  if (preference === 'system') {
    return systemPrefersDark ? 'dark' : 'light'
  }
  return preference
}

/** 系统深色媒体查询串（集中定义，避免多处硬编码）。 */
export const DARK_MEDIA_QUERY = '(prefers-color-scheme: dark)'

/** 主题中文名（设置页展示）。 */
export const THEME_LABELS: Record<ThemePreference, string> = {
  system: '跟随系统',
  light: '浅色',
  dark: '深色',
}

/** 设置键名。 */
export const THEME_SETTING_KEY = 'app.theme'
