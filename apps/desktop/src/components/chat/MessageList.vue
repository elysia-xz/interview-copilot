<script setup lang="ts">
import type { ChatMessage } from '../../composables/useSseChat'
import MessageItem from './MessageItem.vue'

/** 消息列表（TASK-030）：自动滚动到底部。 */
defineProps<{
  messages: ChatMessage[]
  loading?: boolean
}>()

const listRef = ref<HTMLElement | null>(null)

function scrollToBottom(): void {
  const element = listRef.value
  if (element) {
    element.scrollTop = element.scrollHeight
  }
}

defineExpose({ scrollToBottom })
</script>

<template>
  <div ref="listRef" class="message-list">
    <div v-if="loading" class="message-list__loading">加载中…</div>
    <MessageItem v-for="message in messages" :key="message.key" :message="message" />
  </div>
</template>

<style scoped>
.message-list {
  flex: 1;
  overflow-y: auto;
  padding: 16px 20px;
}

.message-list__loading {
  text-align: center;
  color: var(--icp-text-muted);
  font-size: 12px;
  padding: 12px;
}
</style>
