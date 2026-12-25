<script setup lang="ts">
import { computed, onBeforeUnmount, ref } from 'vue'
import { STREAM_GENERATING_LABEL, STREAM_PENDING_LABEL } from '@interview-copilot/shared'
import type { ChatMessage } from '../../composables/useSseChat'
import MarkdownRenderer from './MarkdownRenderer.vue'
import AnswerEvidence from './AnswerEvidence.vue'
import { createCopyFeedback } from '../../services/clipboard'

/** 单条消息气泡（TASK-030；Markdown 渲染在 TASK-031 接入）。 */
const props = defineProps<{
  message: ChatMessage
}>()

/** 推理区默认折叠（TASK-053）：不干扰正文阅读，避免长推理把回答挤走。 */
const reasoningOpen = ref(false)
const reasoningLength = computed(() => Array.from(props.message.reasoning ?? '').length)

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
      <!--
        推理内容默认**折叠**（TASK-053）：不干扰正文阅读，也避免长推理把回答挤走。
        折叠标题只显示字数，正文点击后才展开。
      -->
      <div v-if="props.message.reasoning" class="reasoning">
        <button
          type="button"
          class="reasoning__toggle"
          :aria-expanded="reasoningOpen ? 'true' : 'false'"
          @click="reasoningOpen = !reasoningOpen"
        >
          {{ reasoningOpen ? '收起思考过程' : `展开思考过程（${reasoningLength} 字）` }}
        </button>
        <div v-if="reasoningOpen" class="reasoning__body">{{ props.message.reasoning }}</div>
      </div>

      <MarkdownRenderer
        v-if="props.message.content"
        class="content"
        :content="props.message.content"
        :streaming="props.message.status === 'STREAMING'"
      />
      <div v-else-if="props.message.status === 'STREAMING'" class="content content--placeholder">
        {{ STREAM_GENERATING_LABEL }}
      </div>
      <div v-else-if="props.message.status === 'PENDING'" class="content content--placeholder">
        {{ STREAM_PENDING_LABEL }}
      </div>

      <div v-if="props.message.errorCode" class="error">
        <span class="error__code">{{ props.message.errorCode }}</span>
        <span class="error__message">{{ props.message.errorMessage }}</span>
      </div>

      <!-- TASK-080：证据化回答的状态/证据/缺口/发送范围（V0.1 消息无字段时不渲染） -->
      <AnswerEvidence v-if="props.message.role === 'assistant'" :message="props.message" />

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

.reasoning__toggle {
  background: none;
  border: none;
  padding: 0;
  font-size: 11px;
  color: var(--icp-text-muted);
  cursor: pointer;
  text-decoration: underline;
  text-underline-offset: 2px;
}

.reasoning__toggle:hover {
  color: var(--icp-text);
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
