<script setup lang="ts">
import EmptyState from '../components/common/EmptyState.vue'

/** 供应商与模型管理页（TASK-010 占位；CRUD/测试/同步在 TASK-017/018/049）。 */
</script>

<template>
  <section>
    <header class="page-header">
      <h2>供应商</h2>
      <span class="hint">AI 供应商与模型配置（API Key 只保存在系统凭据管理器）</span>
    </header>

    <EmptyState
      title="尚未加载供应商"
      description="内置 OpenAI / DeepSeek / Anthropic / Gemini / 自定义兼容端点；配置 Key 与模型后可在此管理。"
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
