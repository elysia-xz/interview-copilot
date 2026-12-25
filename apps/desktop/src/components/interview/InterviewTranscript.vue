<script setup lang="ts">
import { computed } from 'vue'
import type { ChatMessage } from '../../composables/useSseChat'
import type { RoleLabels } from '../../services/interview-api'
import { ANSWER_STATUS_META } from '../../services/answer-mode'

/**
 * 面试工作台消息列表（TASK-083）。
 *
 * 角色标签必须由后端根据 `user_role` 反推的 `roleLabels` 提供（ADR-024）；
 * 不按消息内容猜测身份。候选人模式展示问答，面试官模式展示 AI 以本人身份的回答。
 */
const props = defineProps<{
  messages: ChatMessage[]
  labels: RoleLabels
}>()

const visibleMessages = computed(() =>
  props.messages.filter((message) => message.role === 'user' || message.role === 'assistant'),
)

function labelFor(role: string): string {
  return role === 'user' ? props.labels.user : props.labels.assistant
}

function statusLabel(status: string | undefined | null): string {
  if (!status) {
    return ''
  }
  return ANSWER_STATUS_META[status]?.label ?? status
}
</script>

<template>
  <div class="interview-transcript" data-testid="interview-transcript">
    <p v-if="visibleMessages.length === 0" class="interview-transcript__empty">
      还没有对话内容。开始后，面试官的问题或你的提问会显示在这里。
    </p>
    <article
      v-for="message in visibleMessages"
      :key="message.key"
      class="interview-message"
      :class="`interview-message--${message.role}`"
      data-testid="interview-message"
      :data-role="message.role"
      :data-role-label="labelFor(message.role)"
    >
      <div class="interview-message__label">{{ labelFor(message.role) }}</div>
      <div class="interview-message__bubble">
        <div v-if="message.content" class="interview-message__content">{{ message.content }}</div>
        <div
          v-else-if="message.status === 'STREAMING' || message.status === 'PENDING'"
          class="interview-message__content interview-message__content--placeholder"
        >
          {{ message.status === 'STREAMING' ? '生成中…' : '等待中…' }}
        </div>
        <div v-if="message.errorCode" class="interview-message__error">
          {{ message.errorCode }}：{{ message.errorMessage }}
        </div>
        <span
          v-if="message.answerStatus"
          class="interview-message__status"
          :data-testid="'interview-answer-status'"
        >
          {{ statusLabel(message.answerStatus) }}
        </span>
      </div>
    </article>
  </div>
</template>

<style scoped>
.interview-transcript {
  display: flex;
  flex-direction: column;
  gap: 12px;
  padding: 12px 16px;
  overflow-y: auto;
}

.interview-transcript__empty {
  color: var(--icp-text-muted, #909399);
  font-size: 12px;
}

.interview-message {
  display: flex;
  flex-direction: column;
  gap: 4px;
  max-width: 86%;
}

.interview-message--user {
  align-self: flex-end;
  align-items: flex-end;
}

.interview-message--assistant {
  align-self: flex-start;
}

.interview-message__label {
  font-size: 11px;
  color: var(--icp-text-muted, #909399);
}

.interview-message__bubble {
  padding: 8px 10px;
  border-radius: 10px;
  background: var(--icp-bg-muted, #eef0f3);
  font-size: 13px;
  line-height: 1.65;
  word-break: break-word;
}

.interview-message--user .interview-message__bubble {
  background: var(--el-color-primary-light-9, #ecf5ff);
}

.interview-message__content {
  white-space: pre-wrap;
}

.interview-message__content--placeholder {
  color: var(--icp-text-muted, #909399);
}

.interview-message__error {
  margin-top: 4px;
  color: var(--el-color-danger, #f56c6c);
  font-size: 12px;
}

.interview-message__status {
  display: inline-block;
  margin-top: 4px;
  padding: 0 6px;
  border-radius: 999px;
  background: var(--icp-bg, #fff);
  color: var(--icp-text-muted, #909399);
  font-size: 11px;
}
</style>
