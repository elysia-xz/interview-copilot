<script setup lang="ts">
import EmptyState from '../components/common/EmptyState.vue'
import { useUiStore } from '../stores/ui'

/** 问答页（TASK-010 占位；会话与流式问答在 TASK-026/030 实现）。 */
const ui = useUiStore()
</script>

<template>
  <section class="page">
    <header class="page-header">
      <h2>问答</h2>
      <span class="hint">面试问答与实时辅助入口</span>
    </header>

    <EmptyState
      title="尚未开始对话"
      description="配置 AI 供应商与模型后，即可在此发起提问。多轮对话与流式回答将在后续任务接入。"
    >
      <el-button type="primary" :disabled="!ui.isBackendReady">
        {{ ui.isBackendReady ? '新建会话（待接入）' : '本地服务未就绪' }}
      </el-button>
    </EmptyState>
  </section>
</template>

<style scoped>
.page-header {
  display: flex;
  align-items: baseline;
  gap: 12px;
  margin-bottom: 16px;
}

h2 {
  font-size: 16px;
}

.hint {
  font-size: 12px;
  color: var(--icp-text-muted);
}
</style>
