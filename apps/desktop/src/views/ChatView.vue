<script setup lang="ts">
import { computed, onMounted, ref, nextTick, watch } from 'vue'
import { storeToRefs } from 'pinia'
import MessageList from '../components/chat/MessageList.vue'
import ChatInput from '../components/chat/ChatInput.vue'
import EmptyState from '../components/common/EmptyState.vue'
import SessionActions from '../components/history/SessionActions.vue'
import ErrorNotice from '../components/common/ErrorNotice.vue'
import ModelSelector from '../components/chat/ModelSelector.vue'
import { present, type PresentedError } from '../composables/useErrorHandler'
import { FLUSH_CHARS, FLUSH_INTERVAL_MS } from '../composables/useSseChat'
import { fromPersisted, useSseChat } from '../composables/useSseChat'
import { ElMessage } from 'element-plus'
import { useSessionStore } from '../stores/session'
import { useProviderStore } from '../stores/provider'
import { useSettingsStore } from '../stores/settings'
import { useUiStore } from '../stores/ui'
import { listResumes } from '../services/profile-api'
import { listJobs } from '../services/job-api'
import { ANSWER_MODE_OPTIONS } from '../services/answer-mode'

/**
 * 问答主界面（TASK-030）。
 *
 * 结构：授权提示条 → 消息区 → 输入区。
 * 流式逻辑全部在 `useSseChat`，本组件只做编排与渲染。
 */
const ui = useUiStore()
const providerStore = useProviderStore()
const sessionStore = useSessionStore()
const settingsStore = useSettingsStore()
const { streaming: _streaming } = storeToRefs(sessionStore)

const chat = useSseChat()
const chatInputRef = ref<{ restoreText?: (value: string) => void } | null>(null)
/** 首屏供应商/模型加载的共享 Promise：发送时若模型尚未就绪，等待它完成后再判定。 */
let providersBootstrap: Promise<void> | null = null

/** 流式错误 → 统一展示模型（TASK-036）：保留已生成内容，仅追加错误条。 */
const errorDismissed = ref(false)
const presentedError = computed<PresentedError | null>(() => {
  if (errorDismissed.value || !chat.error.value) {
    return null
  }
  return present(chat.error.value, 'banner')
})

function dismissError(): void {
  errorDismissed.value = true
}

/** 新的发送/重试成功后清除错误展示。 */
watch(
  () => chat.isStreaming.value,
  (streaming) => {
    if (streaming) {
      errorDismissed.value = false
    }
  },
)
const listRef = ref<InstanceType<typeof MessageList> | null>(null)

/** 授权提示条：仅会话内 UI 状态，不新增持久化键（切页回来不再提示）。 */
const authNoticeDismissed = ref(false)
const authNoticeVisible = computed(() => !authNoticeDismissed.value)

const noProvider = computed(() => !providerStore.hasAvailableModel)

/** 当前选中的供应商/模型（简化：取第一个启用供应商的第一个模型）。 */
const selection = ref<{ providerId: number; modelKey: string } | null>(null)

/**
 * 证据化问答上下文（TASK-080）：简历、岗位、回答模式。
 *
 * 只有选择了简历才启用证据化问答（发送 resumeId 等可选字段）；
 * 不选择时请求体与 V0.1 完全一致。
 */
const resumes = ref<Array<{ id: number; title: string }>>([])
const jobs = ref<Array<{ id: number; title: string }>>([])
const resumeId = ref<number | null>(null)
const jobId = ref<number | null>(null)
const answerMode = ref<string>('STANDARD')
const evidenceMode = computed(() => typeof resumeId.value === 'number')
const answerModeOptions = ANSWER_MODE_OPTIONS

watch(resumeId, (value) => {
  if (value == null || (value as unknown) === '') {
    resumeId.value = null
    jobId.value = null
  }
  if (typeof jobId.value === 'number' && resumeId.value == null) {
    jobId.value = null
  }
})

/** 加载简历/岗位选项（失败不阻塞问答）。 */
async function loadContextOptions(): Promise<void> {
  try {
    const list = await listResumes()
    resumes.value = list.map((item) => ({ id: item.id, title: item.title }))
  } catch {
    // 后端未就绪/无权限时忽略，不影响普通问答
  }
  try {
    const list = await listJobs()
    jobs.value = list.map((item) => ({ id: item.id, title: item.title }))
  } catch {
    // 同上
  }
}

onMounted(async () => {
  providersBootstrap = (async () => {
    await ensureProvidersLoaded()
    pickDefaultSelection()
  })()
  await providersBootstrap
  await syncSessionMessages(sessionStore.currentSessionId)
  void loadContextOptions()
})

/**
 * 把当前会话的历史消息加载并映射到视图（TASK-042 修复）。
 *
 * 之前只调用 `sessionStore.loadMessages`，消息停留在 store 里没有渲染，
 * 表现为"从历史打开会话后内容为空"。
 */
async function syncSessionMessages(id: number | null): Promise<void> {
  if (id == null) {
    return
  }
  try {
    await sessionStore.loadMessages(id)
    chat.setMessages(fromPersisted(sessionStore.messages))
  } catch {
    // 历史加载失败不阻塞新提问
  }
}

// 切换会话（例如从历史页打开）时同步消息
watch(
  () => sessionStore.currentSessionId,
  async (id, previous) => {
    if (id != null && id !== previous) {
      await syncSessionMessages(id)
    }
  },
)

/**
 * 加载供应商与模型（带重试）。
 *
 * 为什么需要重试：应用刚启动时 preload 的 IPC 处理器可能尚未注册，
 * 或后端仍在校验令牌，`getEndpoint()` 会抛 `COMMON_BACKEND_NOT_READY`。
 * 若只 `catch` 一次，界面会错误地显示「无可用模型」并且再也不刷新。
 */
async function ensureProvidersLoaded(): Promise<void> {
  if (providerStore.hasAvailableModel) {
    return
  }
  const maxAttempts = 20
  for (let attempt = 0; attempt < maxAttempts; attempt += 1) {
    try {
      await providerStore.load({ withDefaults: true })
      if (providerStore.hasAvailableModel || providerStore.providers.length > 0) {
        return
      }
    } catch (error) {
      // 继续重试（后端/Preload 可能尚未就绪）
      console.warn('[chat] provider load failed', (error as Error)?.message)
    }
    await new Promise((resolve) => setTimeout(resolve, 250))
  }
}

/** 切换模型：仅更新本会话选择（历史消息的 provider/model 快照不受影响）。 */
function onModelChange(next: { providerId: number; modelKey: string }): void {
  selection.value = next
}

/**
 * 默认选择优先级：会话已选 > 设置项默认 > 模型自带默认 > 第一个可用模型。
 * 注意：**不静默改写设置**，仅使用并提示。
 */
function pickDefaultSelection(): void {
  const current = sessionStore.currentSession
  if (current?.providerId && current?.modelKey) {
    selection.value = { providerId: current.providerId, modelKey: current.modelKey }
    return
  }
  const fallback = providerStore.resolvedDefault
  selection.value = fallback
    ? { providerId: fallback.providerId, modelKey: fallback.modelKey }
    : null
}

watch(
  () => chat.messages.value.length,
  async () => {
    await nextTick()
    // 跟随模式内部自行判断；这里只做兜底（首次进入/切换会话）
    listRef.value?.scrollToBottom()
  },
)

/** 切换会话：重置滚动状态并滚到底（TASK-035）。 */
watch(
  () => sessionStore.currentSessionId,
  async () => {
    await nextTick()
    await listRef.value?.resetScroll()
  },
)

async function onSend(question: string): Promise<void> {
  if (!selection.value) {
    // AUD-01：启动/刷新后模型列表可能仍在加载。先等首屏加载完成，不能把“还在加载”误判成“未配置供应商”。
    try {
      if (providersBootstrap) {
        await providersBootstrap
      }
    } catch {
      // 加载失败：下面统一按无可用模型处理
    }
    if (!selection.value) {
      pickDefaultSelection()
    }
  }
  if (!selection.value) {
    ElMessage.warning('请先在「供应商」页配置并启用一个 AI 供应商与模型')
    // 输入框在 emit('send') 前已清空：未受理的提问必须回填，避免用户输入丢失（AUD-01）
    chatInputRef.value?.restoreText?.(question)
    return
  }
  sessionStore.setStreaming(true)
  try {
    const chosenResume = typeof resumeId.value === 'number' ? resumeId.value : null
    const chosenJob = typeof jobId.value === 'number' ? jobId.value : null
    await chat.send(question, {
      sessionId: sessionStore.currentSessionId,
      providerId: selection.value.providerId,
      modelKey: selection.value.modelKey,
      resumeId: chosenResume,
      jobId: chosenJob,
      answerMode: chosenResume != null ? answerMode.value : null,
    })
    // 首问后按需自动标题（仅当仍是默认标题且用户未手动改名）
    const newSessionId = chat.sessionId.value
    if (newSessionId != null) {
      await sessionStore.applyAutoTitle(newSessionId, question, {
        autoTitleEnabled: settingsStore.getBoolean('chat.autoTitle'),
      })
      // 新会话需要出现在历史列表中（顶层）
      await refreshSessionsIfNeeded(newSessionId)
    }
  } catch (error) {
    ElMessage.error((error as Error).message)
  } finally {
    sessionStore.setStreaming(false)
  }
}

/** 新建对话：清空当前会话与消息，回到空态（TASK-039）。 */
function onNewChat(): void {
  chat.reset()
  sessionStore.newChat()
}

/** 新会话出现后刷新历史列表（失败不阻塞对话）。 */
async function refreshSessionsIfNeeded(sessionId: number): Promise<void> {
  const exists = sessionStore.sessions.some((item) => item.id === sessionId)
  if (exists) {
    return
  }
  try {
    await sessionStore.loadSessions({ page: 1, size: 50 })
  } catch {
    // 历史列表刷新失败不影响当前对话
  }
}

async function onStop(): Promise<void> {
  await chat.cancel()
}

/** 当前会话被删除：清空本地消息状态，回到空会话。 */
function onSessionRemoved(): void {
  chat.reset()
  sessionStore.selectSession(null)
}

async function onRetry(): Promise<void> {
  sessionStore.setStreaming(true)
  try {
    await chat.retry()
  } finally {
    sessionStore.setStreaming(false)
  }
}
</script>

<template>
  <section class="chat-page">
    <header class="chat-page__header">
      <h2>问答</h2>
      <el-button size="small" :disabled="chat.isStreaming.value" @click="onNewChat">新建对话</el-button>
      <span class="chat-page__hint">流式回答 · 批量渲染（{{ FLUSH_CHARS }} 字符 / {{ FLUSH_INTERVAL_MS }} ms）</span>
      <el-tag v-if="sessionStore.currentSessionId" size="small" type="info">
        会话 #{{ sessionStore.currentSessionId }}
      </el-tag>
      <ModelSelector
        :provider-id="selection?.providerId ?? null"
        :model-key="selection?.modelKey ?? null"
        :disabled="chat.isStreaming.value"
        @change="onModelChange"
      />
      <SessionActions
        v-if="sessionStore.currentSession"
        :session="sessionStore.currentSession"
        @removed="onSessionRemoved"
      />
    </header>

    <!-- TASK-080：证据化问答上下文选择（不选择时保持 V0.1 行为） -->
    <div class="chat-page__context" data-testid="chat-context">
      <div class="chat-page__context-item">
        <span class="chat-page__context-label">简历</span>
        <el-select
          v-model="resumeId"
          data-testid="chat-resume-select"
          class="chat-page__select"
          size="small"
          clearable
          placeholder="不选择（保持 V0.1 问答）"
          :disabled="chat.isStreaming.value"
        >
          <el-option
            v-for="item in resumes"
            :key="item.id"
            :label="item.title"
            :value="item.id"
          />
        </el-select>
      </div>
      <div class="chat-page__context-item">
        <span class="chat-page__context-label">岗位</span>
        <el-select
          v-model="jobId"
          data-testid="chat-job-select"
          class="chat-page__select"
          size="small"
          clearable
          placeholder="不选择岗位"
          :disabled="chat.isStreaming.value || !evidenceMode"
        >
          <el-option v-for="item in jobs" :key="item.id" :label="item.title" :value="item.id" />
        </el-select>
      </div>
      <div class="chat-page__context-item">
        <span class="chat-page__context-label">回答模式</span>
        <el-select
          v-model="answerMode"
          data-testid="chat-answer-mode-select"
          class="chat-page__select chat-page__select--mode"
          size="small"
          :disabled="chat.isStreaming.value || !evidenceMode"
        >
          <el-option
            v-for="item in answerModeOptions"
            :key="item.value"
            :label="item.label"
            :value="item.value"
          />
        </el-select>
      </div>
      <el-tag v-if="evidenceMode" size="small" type="success" data-testid="evidence-mode-tag">
        证据化问答已启用
      </el-tag>
      <span class="chat-page__context-hint">
        启用后仅发送与问题相关的个人事实与岗位要求（不发送简历全文）；未选择简历时保持原有问答行为。
      </span>
    </div>

    <el-alert
      v-if="authNoticeVisible"
      class="chat-page__notice"
      type="warning"
      show-icon
      :closable="true"
      title="使用前请确认已获得授权"
      @close="authNoticeDismissed = true"
    >
      <p>
        本工具仅用于<strong>已获得面试方/考试方明确授权</strong>的场景。请勿用于隐瞒、规避监考或
        违反面试/考试规则的行为；不得伪造经历、学历或技能。是否使用、何时使用由你自行判断并承担相应责任。
      </p>
    </el-alert>

    <ErrorNotice
      v-if="presentedError"
      class="chat-page__notice"
      :error="presentedError"
      @retry="onRetry"
      @close="dismissError"
    />

    <div class="chat-page__body">
      <MessageList
        v-if="chat.messages.value.length > 0"
        ref="listRef"
        :messages="chat.messages.value"
        :loading="sessionStore.loadingMessages"
      />
      <EmptyState
        v-else
        :title="noProvider ? '尚未配置 AI 供应商' : '开始你的第一个提问'"
        :description="
          noProvider
            ? '请先在「供应商」页添加供应商、填入 API Key 并同步模型，然后回到这里提问。'
            : '输入问题后按 Enter 发送，回答会以流式方式实时显示。'
        "
      >
        <el-tag v-if="selection" type="success" size="small">
          {{ selection.modelKey }}
        </el-tag>
      </EmptyState>
    </div>

    <ChatInput
      ref="chatInputRef"
      :streaming="chat.isStreaming.value"
      :disabled="!ui.isBackendReady"
      @send="onSend"
      @stop="onStop"
    />
  </section>
</template>

<style scoped>
.chat-page {
  display: flex;
  flex-direction: column;
  height: 100%;
  min-height: 0;
}

.chat-page__header {
  display: flex;
  align-items: baseline;
  gap: 12px;
  padding: 12px 20px 8px;
}

.chat-page__header h2 {
  font-size: 16px;
}

.chat-page__hint {
  font-size: 12px;
  color: var(--icp-text-muted);
}

.chat-page__context {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 10px;
  padding: 4px 20px 8px;
  font-size: 12px;
  color: var(--icp-text-muted);
}

.chat-page__context-item {
  display: flex;
  align-items: center;
  gap: 6px;
}

.chat-page__context-label {
  white-space: nowrap;
}

.chat-page__select {
  width: 210px;
}

.chat-page__select--mode {
  width: 110px;
}

.chat-page__context-hint {
  flex: 1;
  min-width: 200px;
  font-size: 11px;
  line-height: 1.5;
}

.chat-page__notice {
  margin: 0 20px 10px;
}

.chat-page__notice :deep(p) {
  margin: 4px 0 0;
  font-size: 12px;
  line-height: 1.6;
}

.chat-page__error {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  font-size: 12px;
}

.chat-page__body {
  flex: 1;
  display: flex;
  flex-direction: column;
  min-height: 0;
}
</style>
