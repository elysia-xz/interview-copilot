<script setup lang="ts">
/**
 * 统一空态/引导态/错误态（TASK-055）。
 *
 * 三类语义共用一套视觉，但**文案必须能区分**：
 * - `empty`：确实没有数据；
 * - `guide`：缺配置，需要用户去做某事（给主操作按钮）；
 * - `error`：加载失败，可重试。
 *
 * 可访问性：容器 `role="status"`，主操作按钮由 slot 提供（天然可聚焦）。
 */
withDefaults(
  defineProps<{
    title: string
    description?: string
    /** 语义类型，仅影响图标与配色；具体文案由调用方写清。 */
    variant?: 'empty' | 'guide' | 'error'
  }>(),
  { variant: 'empty' },
)
</script>

<template>
  <div class="empty-state" :data-variant="variant" role="status">
    <div class="empty-state__icon" aria-hidden="true">
      <span v-if="variant === 'error'">!</span>
      <span v-else-if="variant === 'guide'">→</span>
      <span v-else>◻</span>
    </div>
    <h3 class="empty-state__title">{{ title }}</h3>
    <p v-if="description" class="empty-state__description">{{ description }}</p>
    <div v-if="$slots.default" class="empty-state__actions">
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
  padding: 40px 16px;
  color: var(--icp-text-muted);
  text-align: center;
}

.empty-state__icon {
  display: flex;
  align-items: center;
  justify-content: center;
  width: 34px;
  height: 34px;
  border-radius: 50%;
  font-size: 16px;
  background: var(--icp-surface-raised);
  border: 1px solid var(--icp-border);
}

.empty-state[data-variant='error'] .empty-state__icon {
  color: var(--el-color-danger);
  border-color: var(--el-color-danger-light-5);
}

.empty-state[data-variant='guide'] .empty-state__icon {
  color: var(--el-color-primary);
  border-color: var(--el-color-primary-light-5);
}

.empty-state__title {
  font-size: 15px;
  font-weight: 600;
  color: var(--icp-text);
  margin: 0;
}

.empty-state__description {
  font-size: 13px;
  max-width: 460px;
  line-height: 1.7;
  margin: 0;
}

.empty-state__actions {
  margin-top: 8px;
  display: flex;
  gap: 8px;
}
</style>