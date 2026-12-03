/**
 * 主题应用与监听（TASK-048）。
 *
 * 职责：
 * - 把解析后的主题写到 `<html data-theme>`（与 `element-theme.css` 对齐）
 *   并同步 `dark` class（Tailwind `darkMode: 'class'`）；
 * - `system` 模式下监听 `matchMedia`，系统切换深浅色时**无需重启**即跟随；
 * - 通知主进程同步 `nativeTheme.themeSource`（影响原生控件/滚动条）。
 */

import {
  DARK_MEDIA_QUERY,
  normalizeThemePreference,
  resolveTheme,
  type ResolvedTheme,
  type ThemePreference,
} from '../services/theme'

const THEME_ATTR = 'data-theme'
const DARK_CLASS = 'dark'

/** 当前解析结果（供测试断言）。 */
let currentResolved: ResolvedTheme = 'dark'

/** 系统是否深色（不支持的平台按浅色处理）。 */
export function systemPrefersDark(): boolean {
  if (typeof window === 'undefined' || typeof window.matchMedia !== 'function') {
    return false
  }
  return window.matchMedia(DARK_MEDIA_QUERY).matches
}

/** 把主题写到 DOM（幂等）。 */
export function applyThemeToDocument(theme: ResolvedTheme): void {
  if (typeof document === 'undefined') {
    return
  }
  const root = document.documentElement
  root.setAttribute(THEME_ATTR, theme)
  root.classList.toggle(DARK_CLASS, theme === 'dark')
  root.style.colorScheme = theme
  currentResolved = theme
}

/** 当前已应用的主题（测试/诊断用）。 */
export function appliedTheme(): ResolvedTheme {
  return currentResolved
}

/** 解析并应用；返回实际主题。 */
export function applyThemePreference(preference: string | null | undefined): ResolvedTheme {
  const normalized = normalizeThemePreference(preference)
  const theme = resolveTheme(normalized, systemPrefersDark())
  applyThemeToDocument(theme)
  void syncNativeTheme(normalized)
  return theme
}

/**
 * 通知主进程同步原生主题（失败静默：原生控件颜色不影响功能）。
 */
async function syncNativeTheme(preference: ThemePreference): Promise<void> {
  try {
    await window.icp?.window?.setNativeTheme?.({ theme: preference })
  } catch {
    // 主窗口尚未就绪或通道不可用时忽略
  }
}

export interface ThemeWatcher {
  /** 停止监听。 */
  dispose: () => void
}

/**
 * 监听系统主题变化（仅 `system` 偏好下需要）。
 *
 * @param getPreference 每次变化时读取当前偏好（避免闭包捕获旧值）
 * @param onChange 实际主题变化后的回调
 */
export function watchSystemTheme(
  getPreference: () => ThemePreference,
  onChange: (theme: ResolvedTheme) => void,
): ThemeWatcher {
  if (typeof window === 'undefined' || typeof window.matchMedia !== 'function') {
    return { dispose: () => undefined }
  }
  const media = window.matchMedia(DARK_MEDIA_QUERY)
  const listener = (): void => {
    if (getPreference() !== 'system') {
      return
    }
    const theme = resolveTheme('system', media.matches)
    applyThemeToDocument(theme)
    onChange(theme)
  }
  // Safari/旧内核用 addListener；Chromium 用 addEventListener
  if (typeof media.addEventListener === 'function') {
    media.addEventListener('change', listener)
    return { dispose: () => media.removeEventListener('change', listener) }
  }
  media.addListener(listener)
  return { dispose: () => media.removeListener(listener) }
}
