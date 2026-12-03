/**
 * 原生主题同步（TASK-048）。
 *
 * `nativeTheme.themeSource` 只影响**原生控件与滚动条**（窗口内容由渲染层 `data-theme` 控制），
 * 因此启动时读取一次设置即可；之后用户切换主题会走 IPC `icp:window:set-native-theme`。
 *
 * 注：启动读取已合并到 `main/index.ts` 的 `applyStartupSettings`（TASK-051），
 * 本模块只保留纯函数，避免重复请求 `GET /settings`。
 */

import { nativeTheme } from 'electron'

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
