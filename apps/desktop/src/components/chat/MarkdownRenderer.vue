<script setup lang="ts">
import { computed, onBeforeUnmount, ref, watch } from 'vue'
import { createThrottledRenderer, renderMarkdown } from '../../composables/useMarkdown'

/**
 * Markdown 渲染组件（TASK-031）。
 *
 * - 流式内容按 80 ms 节流重渲染，避免逐 delta 全量重排；
 * - 内容结束（非流式）时立即 flush，保证最后一段不丢；
 * - 渲染结果已经过 DOMPurify 清洗，`v-html` 是安全的。
 */
const props = defineProps<{
  content: string
  /** 是否仍在流式生成（决定节流还是立即渲染）。 */
  streaming?: boolean
}>()

const html = ref('')
const renderFailed = ref(false)

const renderer = createThrottledRenderer((next) => {
  html.value = next
})

/** 非流式内容直接渲染（避免首次显示延迟 80 ms）。 */
function renderNow(): void {
  try {
    html.value = renderMarkdown(props.content)
    renderFailed.value = false
  } catch {
    renderFailed.value = true
    html.value = ''
  }
}

watch(
  () => [props.content, props.streaming] as const,
  ([content, streaming]) => {
    if (!content) {
      renderer.dispose()
      html.value = ''
      return
    }
    if (streaming) {
      renderer.push(content)
    } else {
      renderer.dispose()
      renderNow()
    }
  },
  { immediate: true },
)

onBeforeUnmount(() => renderer.dispose())

const isEmpty = computed(() => !props.content)
</script>

<template>
  <div v-if="renderFailed" class="md-fallback">{{ props.content }}</div>
  <div v-else-if="!isEmpty" class="markdown-body" v-html="html" />
</template>

<style scoped>
.md-fallback {
  white-space: pre-wrap;
  word-break: break-word;
}
</style>
