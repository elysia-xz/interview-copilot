<script setup lang="ts">
import { computed, onBeforeUnmount, ref } from 'vue'
import MarkdownRenderer from '../chat/MarkdownRenderer.vue'
import { createCopyFeedback } from '../../services/clipboard'
import type { ChatMessage } from '../../composables/useSseChat'

/**
 * 悬浮窗消息区（TASK-044）：紧凑展示**最近一条问答**，避免小窗口里翻长历史。
 *
 * 渲染复用 `MarkdownRenderer`（含代码高亮与代码块复制按钮），
 * 并在回答下方提供「复制回答」。
 */
const props = defineProps<{
  messages: ChatMessage[]
}>()

/** 最近一条 assistant 消息（可能为空）。 */
const latestAnswer = computed(
  () => [...props.messages].reverse().find((message) => message.role === 'assistant') ?? null,
)

/** 最近一条 user 消息（作为"问"的摘要）。 */
const latestQuestion = computed(
  () => [...props.messages].reverse().find((message) => message.role === 'user') ?? null,
)

const copyState = ref<{ copied: boolean; error: string | null }>({ copied: false, error: null })
const feedback = createCopyFeedback((state) => {
  copyState.value = state
})

onBeforeUnmount(() => feedback.dispose())

async function copyAnswer(): Promise<void> {
  if (latestAnswer.value?.content) {
    await feedback.run(latestAnswer.value.content)
  }
}
</script>

<template>
  <div class="floating-messages">
    <div v-if="!latestAnswer && !latestQuestion" class="floating-messages__empty">
      悬浮窗可直接提问；回答会显示在这里。
    </div>

    <template v-else>
      <div v-if="latestQuestion" class="floating-messages__question">
        <span class="floating-messages__label">问</span>
        <span class="floating-messages__question-text">{{ latestQuestion.content }}</span>
      </div>

      <div v-if="latestAnswer" class="floating-messages__answer" :data-status="latestAnswer.status">
        <MarkdownRenderer
          :content="latestAnswer.content"
          :streaming="latestAnswer.status === 'STREAMING'"
        />
        <div v-if="latestAnswer.status === 'CANCELLED'" class="floating-messages__note">已停止</div>
        <div v-if="latestAnswer.errorCode" class="floating-messages__error">
          {{ latestAnswer.errorCode }}：{{ latestAnswer.errorMessage }}
        </div>
        <div v-if="latestAnswer.content" class="floating-messages__actions">
          <el-button link size="small" @click="copyAnswer">
            {{ copyState.copied ? '已复制' : '复制' }}
          </el-button>
          <span v-if="copyState.error" class="floating-messages__copy-error">{{ copyState.error }}</span>
        </div>
      </div>
    </template>
  </div>
</template>

<style scoped>
.floating-messages {
  flex: 1;
  min-height: 0;
  overflow-y: auto;
  padding: 8px 10px;
  font-size: 12px;
}

.floating-messages__empty {
  color: var(--icp-text-muted);
  font-size: 12px;
  line-height: 1.6;
}

.floating-messages__question {
  display: flex;
  gap: 6px;
  align-items: baseline;
  margin-bottom: 6px;
  color: var(--icp-text-muted);
}

.floating-messages__label {
  flex: 0 0 auto;
  font-size: 10px;
  padding: 0 4px;
  border-radius: 3px;
  background: var(--icp-bg-muted);
}

.floating-messages__question-text {
  overflow: hidden;
  text-overflow: ellipsis;
  display: -webkit-box;
  -webkit-line-clamp: 2;
  -webkit-box-orient: vertical;
  line-clamp: 2;
}

.floating-messages__answer {
  line-height: 1.6;
}

.floating-messages__note {
  margin-top: 4px;
  font-size: 10px;
  color: var(--icp-text-muted);
}

.floating-messages__error {
  margin-top: 4px;
  font-size: 11px;
  color: var(--el-color-danger);
}

.floating-messages__actions {
  margin-top: 6px;
  display: flex;
  align-items: center;
  gap: 8px;
}

.floating-messages__copy-error {
  font-size: 10px;
  color: var(--el-color-danger);
}
</style>
