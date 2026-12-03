/**
 * 原生主题同步（TASK-048）。
 *
 * `nativeTheme.themeSource` 只影响**原生控件与滚动条**（窗口内容由渲染层 `data-theme` 控制），
 * 因此启动时读取一次设置即可；之后用户切换主题会走 IPC `icp:window:set-native-theme`。
 */

import { nativeTheme } from 'electron'

import type { BackendEndpoint } from '@interview-copilot/shared'

/** 后端最小依赖（便于单测注入替身）。 */
export interface SettingsFetcher {
  getEndpoint(): BackendEndpoint
}

type ThemeSource = 'system' | 'light' | 'dark'

/** 把任意值规范为合法 themeSource（脏数据按 system）。 */
export function normalizeThemeSource(value: string | null | undefined): ThemeSource {
  return value === 'light' || value === 'dark' ? value : 'system'
}

/** 应用原生主题（导出便于测试与复用）。 */
export function applyNativeTheme(value: string | null | undefined): ThemeSource {
  const theme = normalizeThemeSource(value)
  nativeTheme.themeSource = theme
  return theme
}

/**
 * 启动时从后端设置读取 `app.theme` 并应用到 nativeTheme。
 *
 * 失败只记录警告：原生控件配色异常不影响功能可用性。
 */
export async function applyNativeThemeFromSettings(backend: SettingsFetcher): Promise<void> {
  try {
    const endpoint = backend.getEndpoint()
    if (!endpoint.apiBase) {
      applyNativeTheme('system')
      return
    }
    const response = await fetch(`${endpoint.apiBase}/settings`, {
      headers: { 'X-ICP-Token': endpoint.token },
    })
    if (!response.ok) {
      applyNativeTheme('system')
      return
    }
    const envelope = (await response.json()) as { data?: Record<string, string> }
    const theme = applyNativeTheme(envelope.data?.['app.theme'])
    console.warn(`[theme] nativeTheme.themeSource=${theme}`)
  } catch (error) {
    applyNativeTheme('system')
    console.warn(`[theme] native theme sync skipped: ${(error as Error).message}`)
  }
}