<script setup lang="ts">
/** 空态容器（TASK-010）：统一的标题 + 说明 + 可选操作区。 */
defineProps<{
  title: string
  description?: string
}>()
</script>

<template>
  <div class="empty-state">
    <div class="icon">◻</div>
    <h3 class="title">{{ title }}</h3>
    <p v-if="description" class="description">{{ description }}</p>
    <div v-if="$slots.default" class="actions">
      <slot />
    </div>
  </div>
</template>

<style scoped>
.empty-state {
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 8px;
  padding: 48px 16px;
  color: var(--icp-text-muted);
  text-align: center;
}

.icon {
  font-size: 28px;
  opacity: 0.6;
}

.title {
  font-size: 15px;
  font-weight: 600;
  color: var(--icp-text);
}

.description {
  font-size: 13px;
  max-width: 420px;
}

.actions {
  margin-top: 8px;
}
</style>
