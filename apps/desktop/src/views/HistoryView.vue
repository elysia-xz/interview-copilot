<script setup lang="ts">
import EmptyState from '../components/common/EmptyState.vue'

/** 历史会话页（TASK-010 占位；列表/搜索/置顶/归档在 TASK-033/034）。 */
</script>

<template>
  <section>
    <header class="page-header">
      <h2>历史</h2>
      <span class="hint">已保存的问答会话</span>
    </header>

    <EmptyState
      title="暂无历史会话"
      description="完成一次问答后，会话会自动保存在本地 SQLite 中，重启应用后仍然可查。"
    />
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
