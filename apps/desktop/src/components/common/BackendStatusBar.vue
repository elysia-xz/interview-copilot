<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref } from 'vue'

import { useUiStore } from '../../stores/ui'

/**
 * 后端状态条（TASK-052）。
 *
 * - STARTING / RECONNECTING：显示进度提示，不阻塞页面；
 * - FAILED：显示中文原因 + 「重试」+「打开日志目录」（`icp:app:open-log-dir`）；
 * - READY：完全隐藏（不占垂直空间）。
 */
const ui = useUiStore()
const retrying = ref(false)

const visible = computed(() => ui.backendStatus !== 'READY')
const failed = computed(() => ui.backendStatus === 'FAILED')

const message = computed(() => {
  if (failed.value) {
    return `本地服务启动失败：${ui.backendMessage || '未知原因'}`
  }
  return '正在启动本地服务…'
})

async function retry(): Promise<void> {
  retrying.value = true
  try {
    // 重新读取后端状态；主进程负责实际重启，这里只刷新界面状态
    const endpoint = await window.icp?.backend?.getEndpoint?.()
    if (endpoint) {
      ui.setBackendStatus(endpoint.status, endpoint.message)
    }
  } catch {
    // 保持 FAILED 状态，用户可再次重试
  } finally {
    retrying.value = false
  }
}

async function openLogDir(): Promise<void> {
  await window.icp?.app?.openLogDir?.()
}

onMounted(() => {
  // 状态由 App.vue 订阅 backend.onStatus 统一维护，这里无需再订阅
})

onBeforeUnmount(() => {
  // 无本地订阅需要清理
})
</script>

<template>
  <div v-if="visible" class="status-bar" :data-status="ui.backendStatus" role="status">
    <span class="status-bar__dot" />
    <span class="status-bar__text">{{ message }}</span>
    <span class="status-bar__spacer" />
    <template v-if="failed">
      <el-button size="small" :loading="retrying" @click="retry">重试</el-button>
      <el-button size="small" link @click="openLogDir">打开日志目录</el-button>
    </template>
  </div>
</template>

<style scoped>
.status-bar {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 6px 12px;
  font-size: 12px;
  background: var(--icp-surface-raised);
  border-bottom: 1px solid var(--icp-border);
  flex: 0 0 auto;
}

.status-bar__dot {
  width: 6px;
  height: 6px;
  border-radius: 50%;
  background: #d0a020;
}

.status-bar[data-status='FAILED'] {
  color: var(--el-color-danger);
  background: var(--el-color-danger-light-9);
}

.status-bar[data-status='FAILED'] .status-bar__dot {
  background: var(--el-color-danger);
}

.status-bar__spacer {
  flex: 1;
}
</style>
