<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import FloatingToolbar from '../components/floating/FloatingToolbar.vue'
import FloatingMessages from '../components/floating/FloatingMessages.vue'
import FloatingInput from '../components/floating/FloatingInput.vue'
import { useSseChat } from '../composables/useSseChat'
import { useProviderStore } from '../stores/provider'
import { present, type PresentedError } from '../composables/useErrorHandler'

/**
 * 悬浮窗页面（TASK-044）。
 *
 * 会话策略（记录于任务报告）：**悬浮窗使用独立会话**——发送时不传 `sessionId`，
 * 由后端自动建会话（标题取问题前 30 字）。这样不会污染主窗口正在看的会话，
 * 也符合"悬浮窗是临时速问"的场景（PRD S2）。
 *
 * 复用能力：`useSseChat`（流式）、`MarkdownRenderer`（渲染/高亮/代码复制）、
 * `createCopyFeedback`（复制反馈）、`useErrorHandler`（错误归一化）。
 */
const router = useRouter()
const providerStore = useProviderStore()
const chat = useSseChat()

const inputRef = ref<InstanceType<typeof FloatingInput> | null>(null)
const error = ref<PresentedError | null>(null)
const selection = ref<{ providerId: number; modelKey: string } | null>(null)

const noProvider = computed(() => !providerStore.hasAvailableModel)

let unsubscribeShortcut: (() => void) | undefined

onMounted(() => {
  // 先订阅快捷键：不能等供应商加载完（否则启动后一段时间内快捷键无效）
  unsubscribeShortcut = window.icp?.shortcut?.onTriggered?.((payload) => {
    // quick_send：只聚焦并全选，不自动发送（避免误发）
    if (payload?.action === 'quick_send') {
      inputRef.value?.focusInput()
    }
  })
  void bootstrap()
})

onBeforeUnmount(() => {
  unsubscribeShortcut?.()
  unsubscribeShortcut = undefined
})

async function bootstrap(): Promise<void> {
  await ensureProvidersLoaded()
  pickDefault()
}

async function ensureProvidersLoaded(): Promise<void> {
  for (let attempt = 0; attempt < 20; attempt += 1) {
    try {
      await providerStore.load({ withDefaults: true })
      if (providerStore.hasAvailableModel) {
        return
      }
    } catch {
      // preload / 后端可能尚未就绪，继续重试
    }
    await new Promise((resolve) => setTimeout(resolve, 250))
  }
}

function pickDefault(): void {
  const fallback = providerStore.resolvedDefault
  selection.value = fallback
    ? { providerId: fallback.providerId, modelKey: fallback.modelKey }
    : null
}

async function onSend(question: string): Promise<void> {
  if (!selection.value) {
    error.value = present(new Error('请先在主窗口配置 AI 供应商'), 'banner')
    return
  }
  error.value = null
  try {
    // 不传 sessionId：由后端自动建会话，避免污染主窗口当前会话
    await chat.send(question, {
      sessionId: null,
      providerId: selection.value.providerId,
      modelKey: selection.value.modelKey,
    })
  } catch (caught) {
    error.value = present(caught, 'banner')
  }
}

async function onStop(): Promise<void> {
  await chat.cancel()
}

async function openMain(): Promise<void> {
  await window.icp?.window?.openMain?.()
}

/** 无供应商时跳主窗口的供应商配置页。 */
async function goConfigure(): Promise<void> {
  await window.icp?.window?.openMain?.()
  await router.push('/providers')
}
</script>

<template>
  <div class="floating-page">
    <FloatingToolbar :streaming="chat.isStreaming.value" @open-main="openMain" />

    <div v-if="error" class="floating-page__error" :data-code="error.code">
      <span class="floating-page__error-text">{{ error.message }}</span>
      <el-button link size="small" @click="error = null">关闭</el-button>
    </div>

    <div v-if="noProvider" class="floating-page__guide">
      <div class="floating-page__guide-title">尚未配置 AI 供应商</div>
      <div class="floating-page__guide-desc">
        请先在主窗口「供应商」页添加供应商并填入 API Key，然后回到悬浮窗提问。
      </div>
      <el-button size="small" type="primary" @click="goConfigure">去配置</el-button>
    </div>

    <FloatingMessages v-else :messages="chat.messages.value" />

    <FloatingInput
      ref="inputRef"
      :streaming="chat.isStreaming.value"
      :disabled="noProvider"
      @send="onSend"
      @stop="onStop"
    />
  </div>
</template>

<style scoped>
.floating-page {
  display: flex;
  flex-direction: column;
  height: 100%;
  min-height: 0;
}

.floating-page__error {
  flex: 0 0 auto;
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 4px 10px;
  font-size: 11px;
  color: var(--el-color-danger);
  background: var(--el-color-danger-light-9);
}

.floating-page__error-text {
  flex: 1;
}

.floating-page__guide {
  flex: 1;
  min-height: 0;
  display: flex;
  flex-direction: column;
  gap: 6px;
  justify-content: center;
  padding: 12px;
}

.floating-page__guide-title {
  font-size: 13px;
  font-weight: 600;
}

.floating-page__guide-desc {
  font-size: 11px;
  line-height: 1.6;
  color: var(--icp-text-muted);
}
</style>
