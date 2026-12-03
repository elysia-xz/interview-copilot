<script setup lang="ts">
import { computed, onMounted, onUnmounted } from 'vue'
import { useRoute } from 'vue-router'

import FloatingLayout from './layouts/FloatingLayout.vue'
import MainLayout from './layouts/MainLayout.vue'
import { useUiStore } from './stores/ui'
import { createThemeController } from './composables/useThemeController'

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
// 主题：由设置项 app.theme 驱动（TASK-048），system 模式自动跟随系统
const theme = createThemeController()

onMounted(async () => {
  await theme.init()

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
  theme.dispose()
})
</script>

<template>
  <component :is="layout" />
</template>
