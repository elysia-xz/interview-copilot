<script setup lang="ts">
import { computed, ref } from 'vue'

import { useUiStore } from '../../stores/ui'

/**
 * 全局离线/后端不可用横幅（TASK-055）。
 *
 * 与标题栏内的 `BackendStatusBar` 分工：
 * - `BackendStatusBar` 贴在标题栏下方，常驻显示 STARTING/FAILED 细节；
 * - 本组件是**页面级**强提示，只在 FAILED/STOPPED（真正不可用）时出现，
 *   明确告知"本地数据暂时不可用"，避免用户看到空白页面却不知道原因。
 */
const ui = useUiStore()
const retrying = ref(false)

const unavailable = computed(
  () => ui.backendStatus === 'FAILED' || ui.backendStatus === 'STOPPED',
)

async function retry(): Promise<void> {
  retrying.value = true
  try {
    const endpoint = await window.icp?.backend?.getEndpoint?.()
    if (endpoint) {
      ui.setBackendStatus(endpoint.status, endpoint.message)
    }
  } catch {
    // 保持不可用状态，允许再次重试
  } finally {
    retrying.value = false
  }
}

async function openLogDir(): Promise<void> {
  await window.icp?.app?.openLogDir?.()
}
</script>

<template>
  <div v-if="unavailable" class="offline-banner" role="alert">
    <span class="offline-banner__icon" aria-hidden="true">!</span>
    <div class="offline-banner__text">
      <strong>后端服务不可用</strong>
      <span class="offline-banner__detail">
        历史会话、设置与问答暂时无法读写；已打开的内容仍可查看，恢复后可重新加载。
      </span>
    </div>
    <el-button size="small" :loading="retrying" @click="retry">重试</el-button>
    <el-button size="small" link @click="openLogDir">查看日志</el-button>
  </div>
</template>

<style scoped>
.offline-banner {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 8px 12px;
  font-size: 12px;
  color: var(--el-color-danger);
  background: var(--el-color-danger-light-9);
  border-bottom: 1px solid var(--el-color-danger-light-5);
  flex: 0 0 auto;
}

.offline-banner__icon {
  flex: 0 0 auto;
  display: flex;
  align-items: center;
  justify-content: center;
  width: 18px;
  height: 18px;
  border-radius: 50%;
  background: var(--el-color-danger);
  color: #fff;
  font-size: 11px;
  font-weight: 700;
}

.offline-banner__text {
  display: flex;
  flex-direction: column;
  gap: 1px;
  margin-right: auto;
}

.offline-banner__detail {
  color: var(--icp-text-muted);
  font-size: 11px;
}
</style>
