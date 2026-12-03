/**
 * 主题控制器（TASK-048）。
 *
 * 单一入口：把「设置项 app.theme」→「DOM data-theme / dark class」→「nativeTheme」串起来，
 * 并负责：
 * - 启动时读取设置并应用（重启后保持所选主题）；
 * - `system` 模式下监听系统深浅色变化，无需重启即跟随；
 * - 切换时先**立即生效**再持久化；持久化失败则回滚 UI 并返回 false。
 */

import { computed, ref, watch, type ComputedRef, type Ref } from 'vue'

import { useSettingsStore } from '../stores/settings'
import {
  THEME_SETTING_KEY,
  normalizeThemePreference,
  resolveTheme,
  type ResolvedTheme,
  type ThemePreference,
} from '../services/theme'
import {
  applyThemePreference,
  applyThemeToDocument,
  systemPrefersDark,
  watchSystemTheme,
  type ThemeWatcher,
} from './useTheme'

export interface ThemeController {
  /** 用户偏好（来自设置项）。 */
  preference: ComputedRef<ThemePreference>
  /** 实际生效的主题。 */
  resolved: Ref<ResolvedTheme>
  /** 启动初始化：加载设置 → 应用 → 监听系统。 */
  init: () => Promise<void>
  /** 切换主题（立即生效 + 持久化；失败回滚）。 */
  setTheme: (next: ThemePreference) => Promise<boolean>
  /** 停止监听（组件卸载时）。 */
  dispose: () => void
}

let watcher: ThemeWatcher | null = null

/** 创建控制器（每次调用返回独立实例，避免测试间串状态）。 */
export function createThemeController(): ThemeController {
  const settings = useSettingsStore()
  const resolved = ref<ResolvedTheme>(
    resolveTheme(normalizeThemePreference(settings.get(THEME_SETTING_KEY)), systemPrefersDark()),
  )

  const preference = computed<ThemePreference>(() =>
    normalizeThemePreference(settings.get(THEME_SETTING_KEY)),
  )

  function apply(): void {
    resolved.value = applyThemePreference(preference.value)
  }

  async function init(): Promise<void> {
    if (!settings.loaded) {
      // 启动早期后端/Preload 可能尚未就绪：**必须重试**，
      // 最多重试 30 s（整机繁忙时后端就绪会明显变慢，窗口太短会导致持久化主题丢失）。
      for (let attempt = 0; attempt < 120 && !settings.loaded; attempt += 1) {
        try {
          await settings.load()
        } catch {
          // 继续重试
        }
        if (!settings.loaded) {
          await new Promise((resolve) => setTimeout(resolve, 250))
        }
      }
    }
    apply()
    watcher?.dispose()
    watcher = watchSystemTheme(
      () => preference.value,
      (theme) => {
        resolved.value = theme
      },
    )
  }

  async function setTheme(next: ThemePreference): Promise<boolean> {
    const previous = preference.value
    if (next === previous) {
      return true
    }
    // 立即生效：不等网络往返，避免"点了没反应"
    settings.set(THEME_SETTING_KEY, next)
    applyThemeToDocument(resolveTheme(next, systemPrefersDark()))
    resolved.value = resolveTheme(next, systemPrefersDark())

    try {
      await settings.save()
      return true
    } catch {
      // 持久化失败：回滚 UI 到原主题（store 内部也会回滚值）
      settings.set(THEME_SETTING_KEY, previous)
      applyThemeToDocument(resolveTheme(previous, systemPrefersDark()))
      resolved.value = resolveTheme(previous, systemPrefersDark())
      return false
    }
  }

  function dispose(): void {
    watcher?.dispose()
    watcher = null
  }

  // 偏好变化（含设置页直接改值）时重新应用
  watch(preference, () => apply())

  return { preference, resolved, init, setTheme, dispose }
}
