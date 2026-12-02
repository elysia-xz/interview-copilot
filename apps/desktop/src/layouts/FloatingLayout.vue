<script setup lang="ts">
/**
 * 悬浮窗布局（TASK-010 基础版）：紧凑、可拖拽、无主导航。
 * 悬浮窗窗口本身由 TASK-043 创建；此处只提供页面骨架。
 */
</script>

<template>
  <div class="floating-layout">
    <header class="floating-header icp-drag">
      <span class="brand">Interview Copilot</span>
      <span class="badge">AI 辅助</span>
    </header>
    <main class="floating-content">
      <router-view />
    </main>
  </div>
</template>

<style scoped>
.floating-layout {
  display: flex;
  flex-direction: column;
  height: 100%;
  background: var(--icp-surface);
}

.floating-header {
  display: flex;
  align-items: center;
  gap: 8px;
  height: 34px;
  padding: 0 10px;
  background: var(--icp-surface-raised);
  border-bottom: 1px solid var(--icp-border);
  user-select: none;
}

.brand {
  font-size: 12px;
  font-weight: 600;
}

.badge {
  font-size: 10px;
  padding: 1px 5px;
  border-radius: 3px;
  background: #2b3a55;
  color: #9fc0ff;
}

.floating-content {
  flex: 1;
  overflow: auto;
  padding: 12px;
}
</style>
