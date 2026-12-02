import { defineStore } from 'pinia'
import { computed, ref } from 'vue'

import type { BackendStatus } from '@interview-copilot/shared'

/**
 * UI 状态（TASK-010 骨架）：后端状态、侧栏折叠、当前主题。
 *
 * 后端状态由主进程 `icp:event:backend-status` 推送；本 store 只负责接收与暴露。
 */
export const useUiStore = defineStore('ui', () => {
  const backendStatus = ref<BackendStatus>('STARTING')
  const backendMessage = ref('正在启动本地服务…')
  const sidebarCollapsed = ref(false)
  const theme = ref<'system' | 'light' | 'dark'>('system')

  const isBackendReady = computed(() => backendStatus.value === 'READY')

  function setBackendStatus(status: BackendStatus, message?: string): void {
    backendStatus.value = status
    backendMessage.value = message ?? status
  }

  function toggleSidebar(): void {
    sidebarCollapsed.value = !sidebarCollapsed.value
  }

  /** 应用主题到根节点（system 时按 prefers-color-scheme 决定）。 */
  function applyTheme(): void {
    const root = document.documentElement
    if (theme.value === 'system') {
      const prefersDark = window.matchMedia?.('(prefers-color-scheme: dark)').matches ?? true
      root.dataset.theme = prefersDark ? 'dark' : 'light'
      return
    }
    root.dataset.theme = theme.value
  }

  function setTheme(next: 'system' | 'light' | 'dark'): void {
    theme.value = next
    applyTheme()
  }

  return {
    backendStatus,
    backendMessage,
    sidebarCollapsed,
    theme,
    isBackendReady,
    setBackendStatus,
    toggleSidebar,
    applyTheme,
    setTheme,
  }
})
