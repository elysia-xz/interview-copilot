<script setup lang="ts">
import { computed, ref } from 'vue'
import type { PresentedError } from '../../composables/useErrorHandler'

/**
 * 统一错误提示组件（TASK-036）。
 *
 * 展示三要素：**中文文案 + 错误码 + 重试按钮**；
 * traceId 与字段明细收在折叠区，便于用户报障而不干扰阅读。
 */
/**
 * 注意：Boolean 类型的 prop 在 Vue 中**缺省会被强制为 false**，
 * 因此不能用 `props.showRetry ?? true` 表达"默认显示"——必须用 withDefaults 给默认值。
 * （曾因此导致「重试」按钮永远不显示，TASK-040 单测发现并修复。）
 */
const props = withDefaults(
  defineProps<{
    error: PresentedError | null
    /** 是否显示重试按钮（仅 retryable 时生效）。 */
    showRetry?: boolean
  }>(),
  { showRetry: true },
)

const emit = defineEmits<{
  retry: []
  close: []
}>()

const expanded = ref(false)

const canRetry = computed(() => (props.showRetry ?? true) && props.error?.retryable)

const fields = computed(() => props.error?.fields ?? [])
</script>

<template>
  <div v-if="props.error" class="error-notice" :data-code="props.error.code">
    <div class="error-notice__main">
      <div class="error-notice__text">
        <div class="error-notice__message">{{ props.error.message }}</div>
        <div class="error-notice__meta">
          <span class="error-notice__code">{{ props.error.code }}</span>
          <span v-if="props.error.action" class="error-notice__action">
            {{ props.error.action }}
          </span>
        </div>
      </div>

      <div class="error-notice__actions">
        <el-button v-if="canRetry" size="small" type="primary" plain @click="emit('retry')">
          重试
        </el-button>
        <el-button
          v-if="props.error.traceId || fields.length > 0"
          link
          size="small"
          @click="expanded = !expanded"
        >
          {{ expanded ? '收起详情' : '详情' }}
        </el-button>
        <el-button v-if="props.error.presentation === 'banner'" link size="small" @click="emit('close')">
          关闭
        </el-button>
      </div>
    </div>

    <div v-if="expanded" class="error-notice__details">
      <div v-if="props.error.traceId" class="error-notice__row">
        <span class="error-notice__label">traceId</span>
        <code class="error-notice__value">{{ props.error.traceId }}</code>
      </div>
      <div v-for="field in fields" :key="field.field" class="error-notice__row">
        <span class="error-notice__label">{{ field.field }}</span>
        <span class="error-notice__value">{{ field.message }}</span>
      </div>
    </div>
  </div>
</template>

<style scoped>
.error-notice {
  border: 1px solid var(--el-color-danger-light-5);
  background: var(--el-color-danger-light-9);
  border-radius: 8px;
  padding: 10px 12px;
  font-size: 12px;
}

.error-notice__main {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 12px;
}

.error-notice__text {
  min-width: 0;
}

.error-notice__message {
  color: var(--el-color-danger);
  font-weight: 500;
  line-height: 1.5;
}

.error-notice__meta {
  margin-top: 3px;
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  color: var(--icp-text-muted);
}

.error-notice__code {
  font-family: ui-monospace, monospace;
}

.error-notice__actions {
  display: flex;
  align-items: center;
  gap: 4px;
  flex-shrink: 0;
}

.error-notice__details {
  margin-top: 8px;
  padding-top: 8px;
  border-top: 1px dashed var(--el-color-danger-light-5);
  display: flex;
  flex-direction: column;
  gap: 4px;
  color: var(--icp-text-muted);
}

.error-notice__row {
  display: flex;
  gap: 8px;
}

.error-notice__label {
  flex: 0 0 auto;
  font-weight: 500;
}

.error-notice__value {
  word-break: break-all;
  font-family: ui-monospace, monospace;
}
</style>
