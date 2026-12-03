<script setup lang="ts">
/**
 * 悬浮窗工具栏（TASK-044）。
 *
 * 拖拽区：整条工具栏可拖动（`icp-drag`），但按钮必须 `icp-no-drag`，
 * 否则点击会被窗口拖拽吞掉。
 */
const props = defineProps<{
  /** 是否正在生成（用于展示"生成中…"）。 */
  streaming?: boolean
}>()

const emit = defineEmits<{
  openMain: []
}>()
</script>

<template>
  <header class="floating-toolbar icp-drag">
    <span class="floating-toolbar__brand">Interview Copilot</span>
    <span class="floating-toolbar__badge">AI 辅助</span>
    <span v-if="props.streaming" class="floating-toolbar__streaming">生成中…</span>
    <span class="floating-toolbar__spacer" />
    <el-button
      class="floating-toolbar__action icp-no-drag"
      link
      size="small"
      title="打开主窗口"
      @click="emit('openMain')"
    >
      主窗口
    </el-button>
  </header>
</template>

<style scoped>
.floating-toolbar {
  display: flex;
  align-items: center;
  gap: 6px;
  height: 32px;
  padding: 0 8px 0 10px;
  background: var(--icp-surface-raised);
  border-bottom: 1px solid var(--icp-border);
  user-select: none;
  flex: 0 0 auto;
}

.floating-toolbar__brand {
  font-size: 12px;
  font-weight: 600;
}

.floating-toolbar__badge {
  font-size: 10px;
  padding: 1px 5px;
  border-radius: 3px;
  background: #2b3a55;
  color: #9fc0ff;
}

.floating-toolbar__streaming {
  font-size: 10px;
  color: var(--el-color-primary);
}

.floating-toolbar__spacer {
  flex: 1;
}

.floating-toolbar__action {
  font-size: 11px;
}
</style>
