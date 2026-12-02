<script setup lang="ts">
import { useUiStore } from '../stores/ui'

/** 悬浮窗页面（TASK-010 占位；窗口与快捷键在 TASK-043/045）。 */
const ui = useUiStore()

async function openMain(): Promise<void> {
  await window.icp.window.openMain()
}
</script>

<template>
  <div class="floating-page">
    <p class="status" :data-status="ui.backendStatus">{{ ui.backendMessage }}</p>
    <p class="hint">悬浮窗问答界面将在后续任务实现。</p>
    <el-button size="small" type="primary" @click="openMain">打开主窗口</el-button>
  </div>
</template>

<style scoped>
.floating-page {
  display: flex;
  flex-direction: column;
  gap: 8px;
  align-items: flex-start;
}

.status {
  font-size: 12px;
  color: var(--icp-text-muted);
}

.hint {
  font-size: 12px;
  color: var(--icp-text-muted);
}
</style>
