<script setup lang="ts">
/**
 * 统一加载态（TASK-055）。
 *
 * `aria-busy` 让读屏软件知道内容仍在加载；`aria-live="polite"` 使状态文本变化可被播报。
 */
withDefaults(
  defineProps<{
    /** 展示文案，默认「加载中…」。 */
    label?: string
    /** 占位块行数（0 表示只显示文案）。 */
    rows?: number
  }>(),
  { label: '加载中…', rows: 3 },
)
</script>

<template>
  <div class="loading-state" role="status" aria-busy="true" aria-live="polite">
    <div class="loading-state__spinner" aria-hidden="true" />
    <span class="loading-state__label">{{ label }}</span>
    <div v-if="rows > 0" class="loading-state__skeleton" aria-hidden="true">
      <span v-for="index in rows" :key="index" class="loading-state__bar" />
    </div>
  </div>
</template>

<style scoped>
.loading-state {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 10px;
  padding: 36px 16px;
  color: var(--icp-text-muted);
}

.loading-state__spinner {
  width: 22px;
  height: 22px;
  border-radius: 50%;
  border: 2px solid var(--icp-border);
  border-top-color: var(--icp-primary);
  animation: icp-spin 0.8s linear infinite;
}

@keyframes icp-spin {
  to {
    transform: rotate(360deg);
  }
}

.loading-state__label {
  font-size: 12px;
}

.loading-state__skeleton {
  width: min(420px, 80%);
  display: flex;
  flex-direction: column;
  gap: 6px;
  margin-top: 4px;
}

.loading-state__bar {
  height: 8px;
  border-radius: 4px;
  background: var(--icp-surface-raised);
}

.loading-state__bar:nth-child(2) {
  width: 88%;
}

.loading-state__bar:nth-child(3) {
  width: 72%;
}
</style>
