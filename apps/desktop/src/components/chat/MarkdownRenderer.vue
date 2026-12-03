<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { createThrottledRenderer, renderMarkdown } from '../../composables/useMarkdown'
import { createCopyFeedback, extractCodeText } from '../../services/clipboard'

/**
 * Markdown 渲染组件（TASK-031 / TASK-032）。
 *
 * - 流式内容按 80 ms 节流重渲染，避免逐 delta 全量重排；
 * - 内容结束（非流式）时立即 flush，保证最后一段不丢；
 * - 渲染结果已经过 DOMPurify 清洗，`v-html` 是安全的；
 * - TASK-032：为每个代码块注入「复制代码」按钮（只复制代码内容）。
 */
const props = defineProps<{
  content: string
  /** 是否仍在流式生成（决定节流还是立即渲染）。 */
  streaming?: boolean
}>()

const html = ref('')
const renderFailed = ref(false)
const rootRef = ref<HTMLElement | null>(null)
const copiedIndex = ref<number | null>(null)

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

/** 渲染后给每个 <pre> 挂一个复制按钮（流式期间不挂，避免闪烁）。 */
/**
 * 首次挂载后注入一次（`immediate` 会在 setup 阶段执行，此时 DOM 还不存在，故用 onMounted）。
 */
onMounted(() => {
  if (!props.streaming) {
    enhanceCodeBlocks()
  }
})

watch(
  () => [html.value, props.streaming] as const,
  ([, streaming]) => {
    if (streaming) {
      return
    }
    // flush: 'post' 已保证 DOM 更新完成，直接注入即可（无需额外微任务）
    enhanceCodeBlocks()
  },
  { flush: 'post' },
)

function enhanceCodeBlocks(): void {
  const root = rootRef.value
  if (!root) {
    return
  }
  const pres = Array.from(root.querySelectorAll('pre'))
  pres.forEach((pre, index) => {
    if (pre.querySelector('.code-copy')) {
      return
    }
    const button = document.createElement('button')
    button.type = 'button'
    button.className = 'code-copy'
    button.textContent = '复制代码'
    button.dataset.index = String(index)
    button.addEventListener('click', async () => {
      const result = await copyCode(pre, index)
      button.textContent = result ? '已复制' : '复制失败'
      setTimeout(() => {
        button.textContent = '复制代码'
      }, 2000)
    })
    pre.appendChild(button)
  })
}

async function copyCode(pre: Element, index: number): Promise<boolean> {
  const text = extractCodeText(pre)
  const feedback = createCopyFeedback(() => {})
  const result = await feedback.run(text)
  feedback.dispose()
  copiedIndex.value = result.ok ? index : null
  return result.ok
}

onBeforeUnmount(() => renderer.dispose())

const isEmpty = computed(() => !props.content)
</script>

<template>
  <div v-if="renderFailed" class="md-fallback">{{ props.content }}</div>
  <div v-else-if="!isEmpty" ref="rootRef" class="markdown-body" v-html="html" />
</template>

<style scoped>
.md-fallback {
  white-space: pre-wrap;
  word-break: break-word;
}
</style>

<style>
/* 代码块复制按钮（非 scoped：按钮由 DOM API 动态注入） */
.markdown-body pre {
  position: relative;
}

.markdown-body pre .code-copy {
  position: absolute;
  top: 6px;
  right: 6px;
  padding: 2px 8px;
  font-size: 11px;
  line-height: 1.6;
  border-radius: 4px;
  border: 1px solid rgba(255, 255, 255, 0.28);
  background: rgba(255, 255, 255, 0.12);
  color: #e6e6e6;
  cursor: pointer;
  opacity: 0;
  transition: opacity 0.15s ease;
}

.markdown-body pre:hover .code-copy {
  opacity: 1;
}

.markdown-body pre .code-copy:hover {
  background: rgba(255, 255, 255, 0.22);
}
</style>