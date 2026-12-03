<script setup lang="ts">
import { computed, ref } from 'vue'

/**
 * 悬浮窗输入区（TASK-044）。
 *
 * 紧凑模式：2 行输入 + 发送/停止。Enter 发送、Shift+Enter 换行、IME 组合不误发。
 */
const props = defineProps<{
  streaming: boolean
  disabled?: boolean
}>()

const emit = defineEmits<{
  send: [question: string]
  stop: []
}>()

const text = ref('')
const textareaRef = ref<HTMLTextAreaElement | null>(null)

const canSend = computed(() => text.value.trim().length > 0 && !props.streaming && !props.disabled)

function submit(): void {
  if (!canSend.value) {
    return
  }
  const question = text.value.trim()
  text.value = ''
  emit('send', question)
}

function onKeydown(event: KeyboardEvent): void {
  if (event.key !== 'Enter') {
    return
  }
  if (event.shiftKey || event.isComposing) {
    return
  }
  event.preventDefault()
  submit()
}

/** quick_send：聚焦并全选，**不自动发送**（避免误发）。 */
function focusInput(): void {
  const element = textareaRef.value
  if (!element) {
    return
  }
  element.focus()
  element.select()
}

defineExpose({ focusInput, text })
</script>

<template>
  <div class="floating-input icp-no-drag">
    <textarea
      ref="textareaRef"
      v-model="text"
      class="floating-input__field"
      rows="2"
      placeholder="输入问题，Enter 发送"
      :disabled="props.disabled"
      @keydown="onKeydown"
    />
    <div class="floating-input__actions">
      <span class="floating-input__hint">Enter 发送 · Shift+Enter 换行</span>
      <el-button v-if="props.streaming" size="small" type="danger" plain @click="emit('stop')">
        停止
      </el-button>
      <el-button v-else size="small" type="primary" :disabled="!canSend" @click="submit">
        发送
      </el-button>
    </div>
  </div>
</template>

<style scoped>
.floating-input {
  flex: 0 0 auto;
  border-top: 1px solid var(--icp-border);
  padding: 6px 8px 8px;
}

.floating-input__field {
  width: 100%;
  resize: none;
  border: 1px solid var(--icp-border);
  border-radius: 6px;
  padding: 6px 8px;
  font-size: 12px;
  line-height: 1.5;
  font-family: inherit;
  background: var(--icp-bg);
  color: inherit;
  outline: none;
}

.floating-input__field:focus {
  border-color: var(--el-color-primary);
}

.floating-input__actions {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-top: 4px;
}

.floating-input__hint {
  margin-right: auto;
  font-size: 10px;
  color: var(--icp-text-muted);
}
</style>
