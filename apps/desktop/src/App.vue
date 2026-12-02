<script setup lang="ts">
import { computed, onMounted, onUnmounted } from 'vue'
import { useRoute } from 'vue-router'

import FloatingLayout from './layouts/FloatingLayout.vue'
import MainLayout from './layouts/MainLayout.vue'
import { useUiStore } from './stores/ui'

/**
 * 根组件：按路由 meta.layout 选择布局。
 *
 * - `main` → MainLayout（标题栏 + 侧栏 + 内容）
 * - `floating` → FloatingLayout（紧凑，无主导航）
 *
 * 同时将主进程的后端状态同步到 Pinia，并应用主题。
 */
const route = useRoute()
const ui = useUiStore()

const layout = computed(() => (route.meta.layout === 'floating' ? FloatingLayout : MainLayout))

let unsubscribe: (() => void) | undefined
let mediaQuery: MediaQueryList | undefined
let mediaHandler: (() => void) | undefined

onMounted(async () => {
  ui.applyTheme()

  // 跟随系统主题变化（仅 system 模式生效）
  mediaQuery = window.matchMedia('(prefers-color-scheme: dark)')
  mediaHandler = (): void => ui.applyTheme()
  mediaQuery.addEventListener('change', mediaHandler)

  try {
    const endpoint = await window.icp.backend.getEndpoint()
    ui.setBackendStatus(endpoint.status, endpoint.message)
  } catch {
    ui.setBackendStatus('STARTING', '正在启动本地服务…')
  }

  unsubscribe = window.icp.backend.onStatus((payload) => {
    ui.setBackendStatus(payload.status, payload.message)
  })
})

onUnmounted(() => {
  unsubscribe?.()
  if (mediaQuery && mediaHandler) {
    mediaQuery.removeEventListener('change', mediaHandler)
  }
})
</script>

<template>
  <component :is="layout" />
</template>
