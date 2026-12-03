<script setup lang="ts">
/** 输入区（TASK-030）：Enter 发送、Shift+Enter 换行、空消息不可发送、流式中显示「停止」。 */
const props = defineProps<{
  streaming: boolean
  disabled?: boolean
}>()

const emit = defineEmits<{
  send: [question: string]
  stop: []
}>()

const text = ref('')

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
  // Shift+Enter 换行，Enter 发送（IME 组合中不发送）
  if (event.shiftKey || event.isComposing) {
    return
  }
  event.preventDefault()
  submit()
}

function stop(): void {
  emit('stop')
}

defineExpose({ text })
</script>

<template>
  <div class="chat-input">
    <textarea
      v-model="text"
      class="chat-input__field"
      rows="3"
      placeholder="输入你的问题，Enter 发送，Shift+Enter 换行"
      :disabled="props.disabled"
      @keydown="onKeydown"
    />
    <div class="chat-input__actions">
      <span class="chat-input__hint">Enter 发送 · Shift+Enter 换行</span>
      <el-button v-if="props.streaming" type="danger" plain size="small" @click="stop">
        停止
      </el-button>
      <el-button v-else type="primary" size="small" :disabled="!canSend" @click="submit">
        发送
      </el-button>
    </div>
  </div>
</template>

<style scoped>
.chat-input {
  border-top: 1px solid var(--icp-border);
  padding: 12px 20px 16px;
  background: var(--icp-bg-elevated, transparent);
}

.chat-input__field {
  width: 100%;
  resize: none;
  border: 1px solid var(--icp-border);
  border-radius: 8px;
  padding: 10px 12px;
  font-size: 13px;
  line-height: 1.6;
  font-family: inherit;
  background: var(--icp-bg);
  color: inherit;
  outline: none;
}

.chat-input__field:focus {
  border-color: var(--el-color-primary);
}

.chat-input__actions {
  display: flex;
  align-items: center;
  justify-content: flex-end;
  gap: 10px;
  margin-top: 8px;
}

.chat-input__hint {
  margin-right: auto;
  font-size: 11px;
  color: var(--icp-text-muted);
}
</style>
