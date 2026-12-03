<script setup lang="ts">
import { onBeforeUnmount, ref } from 'vue'
import type { ChatMessage } from '../../composables/useSseChat'
import MarkdownRenderer from './MarkdownRenderer.vue'
import { createCopyFeedback } from '../../services/clipboard'

/** 单条消息气泡（TASK-030；Markdown 渲染在 TASK-031 接入）。 */
const props = defineProps<{
  message: ChatMessage
}>()

/** 复制反馈（TASK-032）：只复制正文，不含 reasoning 与 UI 标记。 */
const copyState = ref<{ copied: boolean; error: string | null }>({ copied: false, error: null })
const feedback = createCopyFeedback((state) => {
  copyState.value = state
})

onBeforeUnmount(() => feedback.dispose())

async function onCopy(): Promise<void> {
  await feedback.run(props.message.content)
}

const statusText: Record<string, string> = {
  PENDING: '等待中',
  STREAMING: '生成中',
  COMPLETED: '',
  FAILED: '失败',
  CANCELLED: '已停止',
}
</script>

<template>
  <article class="message" :class="`message--${props.message.role}`" :data-status="props.message.status">
    <div class="avatar">{{ props.message.role === 'user' ? '我' : 'AI' }}</div>

    <div class="bubble">
      <div v-if="props.message.reasoning" class="reasoning">
        <div class="reasoning__title">思考过程</div>
        <div class="reasoning__body">{{ props.message.reasoning }}</div>
      </div>

      <MarkdownRenderer
        v-if="props.message.content"
        class="content"
        :content="props.message.content"
        :streaming="props.message.status === 'STREAMING'"
      />
      <div v-else-if="props.message.status === 'STREAMING'" class="content content--placeholder">
        正在生成…
      </div>
      <div v-else-if="props.message.status === 'PENDING'" class="content content--placeholder">
        思考中…
      </div>

      <div v-if="props.message.errorCode" class="error">
        <span class="error__code">{{ props.message.errorCode }}</span>
        <span class="error__message">{{ props.message.errorMessage }}</span>
      </div>

      <div v-if="props.message.role === 'assistant' && props.message.content" class="actions">
        <el-button link size="small" @click="onCopy">
          {{ copyState.copied ? '已复制' : '复制' }}
        </el-button>
        <span v-if="copyState.error" class="actions__error">{{ copyState.error }}</span>
      </div>

      <footer class="meta">
        <span v-if="statusText[props.message.status]" class="meta__status">
          {{ statusText[props.message.status] }}
        </span>
        <span v-if="props.message.usage" class="meta__usage">
          {{ props.message.usage.promptTokens }} + {{ props.message.usage.completionTokens }} tokens
        </span>
        <span v-if="props.message.latencyMs" class="meta__latency">
          {{ props.message.latencyMs }} ms
        </span>
      </footer>
    </div>
  </article>
</template>

<style scoped>
.message {
  display: flex;
  gap: 10px;
  margin-bottom: 16px;
}

.message--user {
  flex-direction: row-reverse;
}

.avatar {
  width: 28px;
  height: 28px;
  flex: 0 0 28px;
  border-radius: 50%;
  display: grid;
  place-items: center;
  font-size: 12px;
  background: var(--icp-bg-muted);
  color: var(--icp-text-muted);
}

.message--assistant .avatar {
  background: var(--el-color-primary-light-8);
  color: var(--el-color-primary);
}

.bubble {
  max-width: min(680px, 78%);
  padding: 10px 12px;
  border-radius: 10px;
  background: var(--icp-bg-muted);
  font-size: 13px;
  line-height: 1.65;
}

.message--user .bubble {
  background: var(--el-color-primary-light-9);
}

.content {
  white-space: pre-wrap;
  word-break: break-word;
}

.content--placeholder {
  color: var(--icp-text-muted);
}

.reasoning {
  margin-bottom: 8px;
  padding: 8px;
  border-left: 2px solid var(--el-color-primary-light-5);
  background: var(--icp-bg-subtle, rgba(0, 0, 0, 0.02));
  border-radius: 4px;
  font-size: 12px;
  color: var(--icp-text-muted);
}

.reasoning__title {
  font-weight: 600;
  margin-bottom: 4px;
}

.reasoning__body {
  white-space: pre-wrap;
}

.error {
  margin-top: 8px;
  padding: 6px 8px;
  border-radius: 6px;
  background: var(--el-color-danger-light-9);
  color: var(--el-color-danger);
  font-size: 12px;
  display: flex;
  gap: 8px;
  align-items: baseline;
}

.error__code {
  font-family: ui-monospace, monospace;
}

.actions {
  margin-top: 8px;
  display: flex;
  align-items: center;
  gap: 8px;
}

.actions__error {
  font-size: 11px;
  color: var(--el-color-danger);
}

.meta {
  margin-top: 6px;
  display: flex;
  gap: 10px;
  font-size: 11px;
  color: var(--icp-text-muted);
}
</style>
