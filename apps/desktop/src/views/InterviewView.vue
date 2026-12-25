<script setup lang="ts">
/**
 * 双角色文本工作台（TASK-083）。
 *
 * - 候选人（CANDIDATE）：AI 面试官按计划提问 → 我作答 → 四维判定 → 追问/纠偏/下一题 → 结束；
 * - 面试官（INTERVIEWER）：我提问，AI 只扮演我本人回答（复用 /chat/completions 的证据化链路）；
 * - 角色标签来自后端按 `user_role` 反推的 `roleLabels`（ADR-024），不按消息内容猜身份；
 * - 留存策略为 DISCARD（结束即删除会话/消息/面试记录）或 SAVE（保留）；
 * - 当前面试的 interviewId 仅保存于本地存储用于“中途退出可恢复”，不保存转写内容。
 */
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage } from 'element-plus'

import ErrorNotice from '../components/common/ErrorNotice.vue'
import ModelSelector from '../components/chat/ModelSelector.vue'
import InterviewTranscript from '../components/interview/InterviewTranscript.vue'
import { useErrorHandler } from '../composables/useErrorHandler'
import { ApiError } from '../services/http'
import {
  fromPersisted,
  useSseChat,
  type ChatMessage,
} from '../composables/useSseChat'
import { useProviderStore } from '../stores/provider'
import { useSettingsStore } from '../stores/settings'
import { listResumes } from '../services/profile-api'
import { listJobs } from '../services/job-api'
import { MATCH_STATUS_META } from '../services/match-api'
import {
  DIMENSION_LABELS,
  DIMENSION_NAMES,
  INTERVIEW_RETENTION_OPTIONS,
  INTERVIEW_ROLE_OPTIONS,
  VERDICT_META,
  createInterviewSession,
  finishInterview,
  getInterviewSession,
  listInterviewMessages,
  nextInterviewQuestion,
  submitInterviewAnswer,
  type AnswerAnalysis,
  type InterviewNext,
  type InterviewPlan,
  type InterviewSession,
} from '../services/interview-api'
import VoiceInput from '../components/interview/VoiceInput.vue'
import { listSttProviders, type SttProviderSummary } from '../services/stt-api'

const ACTIVE_KEY = 'icp.activeInterview.v1'

const providerStore = useProviderStore()
const settingsStore = useSettingsStore()
const { banner, present, clear, canRetry } = useErrorHandler()
const chat = useSseChat()

const loading = ref(true)
const busy = ref<string | null>(null)
const resumes = ref<Array<{ id: number; title: string; active?: boolean }>>([])
const jobs = ref<Array<{ id: number; title: string; active?: boolean }>>([])
const sttProviders = ref<SttProviderSummary[]>([])
const form = reactive({
  userRole: 'CANDIDATE' as 'CANDIDATE' | 'INTERVIEWER',
  resumeId: '' as number | '',
  jobId: '' as number | '',
  plannedTurns: 5,
  transcriptRetention: 'DISCARD' as 'DISCARD' | 'SAVE',
  // TASK-086：默认不使用语音；只有用户显式选择已有凭据的 STT 供应商才启用录音入口
  sttProviderId: '' as number | '',
})

const session = ref<InterviewSession | null>(null)
const plan = ref<InterviewPlan | null>(null)
const pendingQuestion = ref<{
  kind: string
  question: string
  turnNo: number
  followUpNo: number
} | null>(null)
const awaitingNext = ref(false)
const planFinished = ref(false)
const finished = ref(false)
const finishedNotice = ref('')
const transcriptNotice = ref('')
const lastAnalysis = ref<AnswerAnalysis | null>(null)
const answerText = ref('')
const candidateMessages = ref<ChatMessage[]>([])
const selection = ref<{ providerId: number; modelKey: string } | null>(null)

const isCandidate = computed(() => session.value?.userRole === 'CANDIDATE')
const isInterviewer = computed(() => session.value?.userRole === 'INTERVIEWER')
const roleLabels = computed(
  () => session.value?.roleLabels ?? { user: '我', assistant: 'AI' },
)
const roleOption = computed(() =>
  INTERVIEW_ROLE_OPTIONS.find((option) => option.value === form.userRole),
)
const messages = computed<ChatMessage[]>(() =>
  isCandidate.value ? candidateMessages.value : chat.messages.value,
)
const verdictMeta = computed(() => {
  if (!lastAnalysis.value) {
    return null
  }
  return (
    VERDICT_META[lastAnalysis.value.verdict] ?? {
      label: lastAnalysis.value.verdict,
      tone: 'info' as const,
      hint: '',
    }
  )
})
const canFinish = computed(() => Boolean(session.value) && !finished.value && busy.value == null)
const canSubmitAnswer = computed(
  () =>
    Boolean(session.value) &&
    !finished.value &&
    isCandidate.value &&
    !planFinished.value &&
    !awaitingNext.value &&
    pendingQuestion.value != null &&
    answerText.value.trim().length > 0 &&
    busy.value == null,
)
const canContinue = computed(
  () =>
    Boolean(session.value) &&
    !finished.value &&
    isCandidate.value &&
    !planFinished.value &&
    awaitingNext.value &&
    busy.value == null,
)
const canSendQuestion = computed(
  () =>
    Boolean(session.value) &&
    !finished.value &&
    isInterviewer.value &&
    !chat.isStreaming.value &&
    answerText.value.trim().length > 0 &&
    selection.value != null,
)
const showComposer = computed(() => {
  if (finished.value || !session.value) {
    return false
  }
  if (isInterviewer.value) {
    return true
  }
  return !planFinished.value
})

/** TASK-086：仅当本场启用了语音且绑定了 STT 供应商、且存在可提交的位置时才显示录音入口。 */
const voiceGloballyEnabled = computed(() => settingsStore.getBoolean('privacy.voiceInputEnabled'))

const voiceAvailable = computed(() => {
  if (!session.value || finished.value || !voiceGloballyEnabled.value) {
    return false
  }
  if (!session.value.voiceEnabled || session.value.sttProviderId == null) {
    return false
  }
  if (isInterviewer.value) {
    return !chat.isStreaming.value
  }
  return isCandidate.value && pendingQuestion.value != null && !awaitingNext.value
})

function onVoiceConfirmed(text: string): void {
  // 只把用户确认后的文字填入输入框；不会自动发送，用户仍需点击提交/发送
  answerText.value = text
}

// ---------- 本地指针（仅 interviewId，不含转写内容） ----------

function savePointer(data: {
  id: number
  sessionId: number
  userRole: string
}): void {
  try {
    // 仅保存定位信息，不保存转写内容
    localStorage.setItem(
      ACTIVE_KEY,
      JSON.stringify({
        interviewId: data.id,
        chatSessionId: data.sessionId,
        userRole: data.userRole,
      }),
    )
  } catch {
    // localStorage 不可用时不影响当前会话
  }
}

function clearPointer(): void {
  try {
    localStorage.removeItem(ACTIVE_KEY)
  } catch {
    // 忽略
  }
}

function readPointer(): { interviewId: number } | null {
  try {
    const raw = localStorage.getItem(ACTIVE_KEY)
    if (!raw) {
      return null
    }
    const parsed = JSON.parse(raw) as { interviewId?: unknown }
    const id = Number(parsed.interviewId)
    return Number.isFinite(id) && id > 0 ? { interviewId: id } : null
  } catch {
    return null
  }
}

// ---------- 初始化 / 恢复 ----------

async function loadOptions(): Promise<void> {
  try {
    resumes.value = await listResumes()
  } catch {
    resumes.value = []
  }
  try {
    jobs.value = await listJobs()
  } catch {
    jobs.value = []
  }
  try {
    await settingsStore.load()
  } catch {
    // 设置不可用：语音总开关按默认关闭处理
  }
  try {
    sttProviders.value = voiceGloballyEnabled.value
      ? (await listSttProviders()).filter((item) => item.enabled && item.hasCredential)
      : []
  } catch {
    sttProviders.value = []
  }
  if (form.resumeId === '') {
    const active = resumes.value.find((item) => item.active) ?? resumes.value[0]
    if (active) {
      form.resumeId = active.id
    }
  }
  if (form.jobId === '') {
    const active = jobs.value.find((item) => item.active) ?? jobs.value[0]
    if (active) {
      form.jobId = active.id
    }
  }
}

async function ensureProviders(): Promise<void> {
  if (!providerStore.hasAvailableModel) {
    try {
      await providerStore.load({ withDefaults: true })
    } catch {
      // 供应商不可用不阻塞候选人流程；面试官发送时会提示
    }
  }
  if (!selection.value) {
    const fallback = providerStore.resolvedDefault
    selection.value = fallback
      ? { providerId: fallback.providerId, modelKey: fallback.modelKey }
      : null
  }
}

function onModelChange(next: { providerId: number; modelKey: string }): void {
  selection.value = next
}

function hydrateSession(data: InterviewSession): void {
  session.value = data
  plan.value = null
  pendingQuestion.value = null
  awaitingNext.value = false
  planFinished.value = false
  finished.value = data.status !== 'ACTIVE'
  finishedNotice.value = ''
  transcriptNotice.value = ''
  lastAnalysis.value = null
  answerText.value = ''
  candidateMessages.value = []
  chat.reset()
}

async function refreshCandidateMessages(): Promise<void> {
  if (!session.value) {
    return
  }
  try {
    const items = await listInterviewMessages(session.value.sessionId)
    candidateMessages.value = fromPersisted(items)
  } catch {
    // 消息刷新失败不阻断当前问答
  }
}

function applyNext(data: InterviewNext): void {
  plan.value = data.plan ?? null
  planFinished.value = data.finished === true
  pendingQuestion.value = data.question
    ? {
        kind: data.kind,
        question: data.question,
        turnNo: data.turnNo,
        followUpNo: data.followUpNo,
      }
    : null
  awaitingNext.value = false
  lastAnalysis.value = data.analysis ?? null
}

async function initializeCandidate(): Promise<void> {
  if (!session.value) {
    return
  }
  const next = await nextInterviewQuestion(session.value.id)
  applyNext(next)
  await refreshCandidateMessages()
}

async function initializeInterviewer(): Promise<void> {
  if (!session.value) {
    return
  }
  await ensureProviders()
  try {
    const items = await listInterviewMessages(session.value.sessionId)
    chat.setMessages(fromPersisted(items))
  } catch {
    chat.setMessages([])
  }
  if (session.value.resumeId == null) {
    transcriptNotice.value = '本场未绑定简历：AI 不会引用个人经历事实，只按通用知识回答。'
  } else if (session.value.jobId == null) {
    transcriptNotice.value = '本场未绑定岗位：AI 将按简历事实回答，不参考岗位要求。'
  }
}

async function restoreActive(): Promise<boolean> {
  const pointer = readPointer()
  if (!pointer) {
    return false
  }
  try {
    const data = await getInterviewSession(pointer.interviewId)
    if (data.status !== 'ACTIVE') {
      clearPointer()
      ElMessage.info('上一次面试已结束，请开始新的面试')
      return false
    }
    hydrateSession(data)
    savePointer(data)
    if (data.userRole === 'CANDIDATE') {
      await initializeCandidate()
    } else {
      await initializeInterviewer()
    }
    return true
  } catch (error) {
    clearPointer()
    resetWorkbench()
    if (
      error instanceof ApiError &&
      (error.code === 'COMMON_NOT_FOUND' || error.code === 'INTERVIEW_SESSION_CLOSED')
    ) {
      ElMessage.info('上一次面试已结束或不存在，请开始新的面试')
      return false
    }
    present(error, 'banner')
    return false
  }
}

// ---------- 流程操作 ----------

function resetWorkbench(): void {
  session.value = null
  plan.value = null
  pendingQuestion.value = null
  awaitingNext.value = false
  planFinished.value = false
  finished.value = false
  finishedNotice.value = ''
  transcriptNotice.value = ''
  lastAnalysis.value = null
  answerText.value = ''
  candidateMessages.value = []
  chat.reset()
}

async function startInterview(): Promise<void> {
  busy.value = 'create'
  clear()
  try {
    const created = await createInterviewSession({
      userRole: form.userRole,
      transcriptRetention: form.transcriptRetention,
      resumeId: form.resumeId === '' ? undefined : Number(form.resumeId),
      jobId: form.jobId === '' ? undefined : Number(form.jobId),
      plannedTurns:
        form.userRole === 'CANDIDATE' ? Math.max(1, Number(form.plannedTurns) || 5) : undefined,
      sttProviderId: form.sttProviderId === '' ? undefined : Number(form.sttProviderId),
      voiceEnabled: form.sttProviderId !== '',
    })
    hydrateSession(created)
    savePointer(created)
    if (created.userRole === 'CANDIDATE') {
      await initializeCandidate()
    } else {
      await initializeInterviewer()
    }
    ElMessage.success('面试已创建')
  } catch (error) {
    present(error, 'banner')
  } finally {
    busy.value = null
  }
}

async function submitAnswer(): Promise<void> {
  if (!session.value || !isCandidate.value || !pendingQuestion.value) {
    return
  }
  const text = answerText.value.trim()
  if (!text) {
    return
  }
  busy.value = 'answer'
  clear()
  try {
    const result = await submitInterviewAnswer(session.value.id, text)
    lastAnalysis.value = result.analysis
    awaitingNext.value = true
    pendingQuestion.value = null
    answerText.value = ''
    await refreshCandidateMessages()
  } catch (error) {
    present(error, 'banner')
  } finally {
    busy.value = null
  }
}

async function continueInterview(): Promise<void> {
  if (!session.value || !isCandidate.value) {
    return
  }
  busy.value = 'next'
  clear()
  try {
    const next = await nextInterviewQuestion(session.value.id)
    applyNext(next)
    await refreshCandidateMessages()
  } catch (error) {
    present(error, 'banner')
  } finally {
    busy.value = null
  }
}

async function sendQuestion(): Promise<void> {
  if (!session.value || !isInterviewer.value) {
    return
  }
  const question = answerText.value.trim()
  if (!question) {
    return
  }
  if (!selection.value) {
    ElMessage.warning('请先在「供应商」页配置并启用 AI 供应商与模型')
    return
  }
  const options = {
    sessionId: session.value.sessionId,
    providerId: selection.value.providerId,
    modelKey: selection.value.modelKey,
    resumeId: session.value.resumeId ?? null,
    jobId: session.value.jobId ?? null,
    answerMode:
      session.value.answerMode ?? (session.value.resumeId != null ? 'STANDARD' : null),
  }
  answerText.value = ''
  clear()
  try {
    await chat.send(question, options)
  } catch (error) {
    ElMessage.error((error as Error).message)
  }
}

async function finishCurrent(): Promise<void> {
  if (!session.value || finished.value) {
    return
  }
  busy.value = 'finish'
  clear()
  try {
    const result = await finishInterview(session.value.id)
    finished.value = true
    finishedNotice.value = result.transcriptDeleted
      ? '面试已结束：本场会话与消息已按「不保存」策略删除。'
      : '面试已结束：本场记录已保存。'
    clearPointer()
    if (result.transcriptDeleted) {
      candidateMessages.value = []
      chat.reset()
      plan.value = null
      pendingQuestion.value = null
      awaitingNext.value = false
      lastAnalysis.value = null
    }
    ElMessage.success(result.transcriptDeleted ? '已结束并清理本场记录' : '已结束并保存记录')
  } catch (error) {
    present(error, 'banner')
  } finally {
    busy.value = null
  }
}

function newInterview(): void {
  clearPointer()
  resetWorkbench()
  clear()
}

function statusLabel(status?: string | null): string {
  if (!status) {
    return ''
  }
  return MATCH_STATUS_META[status]?.label ?? status
}

onMounted(async () => {
  loading.value = true
  await loadOptions()
  await ensureProviders()
  await restoreActive()
  loading.value = false
})
</script>

<template>
  <section class="interview-page">
    <header class="interview-page__head">
      <h1>模拟面试</h1>
      <p class="interview-page__hint">
        双角色文本工作台：候选人由 AI 面试官按计划提问、追问与纠偏；面试官由 AI
        只扮演你本人回答（依据已确认事实与岗位要求，不编造经历）。
      </p>
    </header>

    <ErrorNotice v-if="banner" :error="banner" :show-retry="canRetry" @retry="restoreActive" @close="clear" />

    <p v-if="loading" class="interview-loading">正在加载…</p>

    <template v-else-if="!session">
      <div class="interview-form" data-testid="interview-create-form">
        <label class="interview-field">
          <span>我的角色</span>
          <select v-model="form.userRole" data-testid="interview-role-select">
            <option
              v-for="option in INTERVIEW_ROLE_OPTIONS"
              :key="option.value"
              :value="option.value"
            >
              {{ option.label }} — {{ option.hint }}
            </option>
          </select>
        </label>
        <p class="interview-field__hint">{{ roleOption?.hint }}</p>

        <label class="interview-field">
          <span>简历（可选）</span>
          <select v-model="form.resumeId" data-testid="interview-resume-select">
            <option value="">不绑定简历（按通用知识回答）</option>
            <option v-for="item in resumes" :key="item.id" :value="item.id">
              {{ item.title }}
            </option>
          </select>
        </label>
        <label class="interview-field">
          <span>岗位（可选）</span>
          <select v-model="form.jobId" data-testid="interview-job-select">
            <option value="">不绑定岗位</option>
            <option v-for="item in jobs" :key="item.id" :value="item.id">
              {{ item.title }}
            </option>
          </select>
        </label>
        <label v-if="form.userRole === 'CANDIDATE'" class="interview-field">
          <span>计划题数</span>
          <input
            v-model.number="form.plannedTurns"
            type="number"
            min="1"
            max="20"
            data-testid="interview-turns-input"
          />
        </label>
        <label class="interview-field">
          <span>留存策略</span>
          <select v-model="form.transcriptRetention" data-testid="interview-retention-select">
            <option
              v-for="option in INTERVIEW_RETENTION_OPTIONS"
              :key="option.value"
              :value="option.value"
            >
              {{ option.label }} — {{ option.hint }}
            </option>
          </select>
        </label>
        <p
          class="interview-field__warn"
          :data-testid="'interview-retention-warning'"
        >
          {{
            form.transcriptRetention === 'DISCARD'
              ? '结束面试会删除本场会话与消息（数据库不留记录）。'
              : '结束面试会保留本场记录，可回看。'
          }}
        </p>
        <label class="interview-field">
          <span>语音输入（可选，默认关闭）</span>
          <select
            v-model="form.sttProviderId"
            data-testid="interview-stt-provider-select"
            :disabled="!voiceGloballyEnabled"
          >
            <option value="">
              {{ voiceGloballyEnabled ? '不使用语音输入（纯文字）' : '语音已关闭（请在设置中开启语音输入总开关）' }}
            </option>
            <option v-for="item in sttProviders" :key="item.id" :value="item.id">
              {{ item.name }}（{{ item.code }}，已配置 Key）
            </option>
          </select>
        </label>
        <p class="interview-field__hint">
          选择 STT 供应商后，本场工作台会出现「开始录音」：点击后才请求麦克风，录音与转写仅在内存中处理；
          音频不落盘，转写文本需你编辑并确认后才会填入输入框。语音可随时改用文字输入。
        </p>
        <p class="interview-field__hint" data-testid="voice-send-scope">
          <strong>语音发送范围：</strong>录音只发送给你在本场选择的 STT 供应商用于转写（可能产生其费用）；
          确认后的文字才会发送给当前 AI 供应商用于问答/面试；不发送整份简历或 JD 原文；本地不保存音频
          （“本地不保存音频”不等于“供应商不保存音频”，使用前请自行核实供应商数据政策）。
        </p>
        <p class="interview-field__hint">
          AI 只模拟你本人，不提供“理想候选人”选项。
        </p>
        <button
          type="button"
          class="interview-btn interview-btn--primary"
          data-testid="interview-start"
          :disabled="busy != null"
          @click="startInterview"
        >
          {{ busy === 'create' ? '正在创建…' : '开始面试' }}
        </button>
      </div>
    </template>

    <template v-else>
      <div class="interview-session-bar" data-testid="interview-session-bar">
        <span class="interview-tag" data-testid="interview-role-tag">
          {{ session.roleLabels.user }} / {{ session.roleLabels.assistant }}
        </span>
        <span class="interview-tag" data-testid="interview-retention-tag">
          {{ session.transcriptRetention === 'SAVE' ? '保存本场记录' : '不保存（结束后删除）' }}
        </span>
        <span class="interview-tag">{{ session.title || '模拟面试' }}</span>
        <ModelSelector
          v-if="isInterviewer"
          :provider-id="selection?.providerId ?? null"
          :model-key="selection?.modelKey ?? null"
          :disabled="chat.isStreaming.value"
          @change="onModelChange"
        />
        <button
          type="button"
          class="interview-btn"
          data-testid="interview-finish"
          :disabled="!canFinish"
          @click="finishCurrent"
        >
          {{ busy === 'finish' ? '正在结束…' : '结束面试' }}
        </button>
      </div>

      <p v-if="transcriptNotice" class="interview-notice" data-testid="interview-notice">
        {{ transcriptNotice }}
      </p>

      <section v-if="plan" class="interview-plan" data-testid="interview-plan">
        <h2>面试计划（{{ plan.totalTurns }} 题）</h2>
        <p v-if="plan.notice" class="interview-plan__notice">{{ plan.notice }}</p>
        <ol class="interview-plan__list">
          <li
            v-for="item in plan.items"
            :key="item.turnNo"
            class="interview-plan__item"
            :class="{ 'interview-plan__item--asked': item.asked }"
            :data-turn="item.turnNo"
            :data-asked="String(item.asked)"
          >
            <span class="interview-plan__state">{{ item.asked ? '已问' : '待问' }}</span>
            <span class="interview-plan__meta">
              第{{ item.turnNo }}题
              <template v-if="item.category"> · [{{ item.category }}]</template>
              <template v-if="item.skill"> · {{ item.skill }}</template>
              <template v-if="item.status"> · {{ statusLabel(item.status) }}</template>
            </span>
            <span class="interview-plan__q">{{ item.question }}</span>
          </li>
        </ol>
      </section>

      <InterviewTranscript
        class="interview-page__transcript"
        :messages="messages"
        :labels="roleLabels"
      />

      <section
        v-if="lastAnalysis && verdictMeta"
        class="answer-analysis"
        data-testid="answer-analysis"
      >
        <div class="answer-analysis__head">
          <span
            class="answer-analysis__verdict"
            :class="`answer-analysis__verdict--${verdictMeta.tone}`"
            data-testid="answer-verdict"
          >
            {{ verdictMeta.label }}
          </span>
          <span class="answer-analysis__hint">{{ verdictMeta.hint }}</span>
        </div>
        <p class="answer-analysis__reason">{{ lastAnalysis.reason }}</p>
        <ul class="answer-analysis__dims">
          <li
            v-for="field in ['correctness', 'depth', 'authenticity', 'tradeoff']"
            :key="field"
            :data-dimension="field"
          >
            {{ DIMENSION_NAMES[field] }}：{{
              DIMENSION_LABELS[field]?.[lastAnalysis[field]] ?? lastAnalysis[field]
            }}
          </li>
        </ul>
      </section>

      <section
        v-if="finished"
        class="interview-finished"
        data-testid="interview-finished-notice"
      >
        <p>{{ finishedNotice }}</p>
        <button
          type="button"
          class="interview-btn interview-btn--primary"
          data-testid="interview-new"
          @click="newInterview"
        >
          新建面试
        </button>
      </section>

      <template v-else>
        <p
          v-if="isCandidate && planFinished"
          class="interview-notice"
          data-testid="interview-plan-finished"
        >
          面试题目已全部完成，请点击「结束面试」。
        </p>
        <div v-if="showComposer" class="interview-composer">
          <!-- TASK-086：录音入口仅在用户显式点击后请求麦克风；确认后的文字只填入下方输入框 -->
          <VoiceInput
            v-if="voiceAvailable"
            :interview-id="session.id"
            :provider-id="session.sttProviderId ?? null"
            :enabled="true"
            :disabled="busy != null"
            @confirmed="onVoiceConfirmed"
          />
          <textarea
            v-model="answerText"
            class="interview-composer__input"
            rows="3"
            :data-testid="isCandidate ? 'interview-answer-input' : 'interview-question-input'"
            :placeholder="
              isCandidate
                ? pendingQuestion
                  ? '输入你的回答（Ctrl+Enter 提交）…'
                  : '请先获取下一题/追问…'
                : '输入你想问候选人的问题（Ctrl+Enter 发送）…'
            "
            :disabled="
              isCandidate
                ? busy != null || !pendingQuestion || awaitingNext
                : chat.isStreaming.value || busy != null
            "
            @keydown.ctrl.enter.prevent="isCandidate ? submitAnswer() : sendQuestion()"
          />
          <div class="interview-composer__actions">
            <template v-if="isCandidate">
              <button
                v-if="pendingQuestion"
                type="button"
                class="interview-btn interview-btn--primary"
                data-testid="interview-submit-answer"
                :disabled="!canSubmitAnswer"
                @click="submitAnswer"
              >
                提交回答
              </button>
              <button
                v-else-if="awaitingNext"
                type="button"
                class="interview-btn interview-btn--primary"
                data-testid="interview-continue"
                :disabled="!canContinue"
                @click="continueInterview"
              >
                {{ busy === 'next' ? '正在获取…' : '继续（下一题/追问）' }}
              </button>
              <button
                v-else
                type="button"
                class="interview-btn interview-btn--primary"
                data-testid="interview-fetch-question"
                :disabled="busy != null"
                @click="continueInterview"
              >
                {{ busy === 'next' ? '正在获取…' : '获取下一题' }}
              </button>
            </template>
            <template v-else>
              <button
                type="button"
                class="interview-btn interview-btn--primary"
                data-testid="interview-send-question"
                :disabled="!canSendQuestion"
                @click="sendQuestion"
              >
                {{ chat.isStreaming.value ? '生成中…' : '发送' }}
              </button>
            </template>
          </div>
        </div>
      </template>
    </template>
  </section>
</template>

<style scoped>
.interview-page {
  display: flex;
  flex-direction: column;
  gap: 10px;
  height: 100%;
  min-height: 0;
  padding: 16px 20px;
  box-sizing: border-box;
}

.interview-page__head h1 {
  font-size: 18px;
  margin: 0 0 4px;
}

.interview-page__hint {
  margin: 0;
  color: var(--icp-text-muted, #909399);
  font-size: 12px;
  line-height: 1.6;
}

.interview-loading {
  color: var(--icp-text-muted, #909399);
  font-size: 12px;
}

.interview-form {
  display: flex;
  flex-direction: column;
  gap: 10px;
  max-width: 720px;
}

.interview-field {
  display: flex;
  flex-direction: column;
  gap: 4px;
  font-size: 12px;
  color: var(--icp-text-muted, #606266);
}

.interview-field select,
.interview-field input {
  padding: 6px 8px;
  font-size: 13px;
  border: 1px solid var(--icp-border, #dcdfe6);
  border-radius: 6px;
  background: var(--icp-bg, #fff);
  color: var(--icp-text, #303133);
}

.interview-field__hint {
  margin: 0;
  font-size: 12px;
  color: var(--icp-text-muted, #909399);
  line-height: 1.6;
}

.interview-field__warn {
  margin: 0;
  font-size: 12px;
  color: var(--el-color-warning, #e6a23c);
  line-height: 1.6;
}

.interview-btn {
  padding: 6px 14px;
  font-size: 13px;
  border: 1px solid var(--icp-border, #dcdfe6);
  border-radius: 6px;
  background: var(--icp-bg, #fff);
  color: var(--icp-text, #303133);
  cursor: pointer;
}

.interview-btn:disabled {
  opacity: 0.55;
  cursor: not-allowed;
}

.interview-btn--primary {
  border-color: var(--el-color-primary, #409eff);
  background: var(--el-color-primary, #409eff);
  color: #fff;
}

.interview-session-bar {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 8px;
}

.interview-tag {
  padding: 2px 8px;
  border-radius: 999px;
  background: var(--icp-bg-muted, #eef0f3);
  font-size: 12px;
  color: var(--icp-text-muted, #606266);
}

.interview-notice {
  margin: 0;
  padding: 6px 10px;
  border-radius: 6px;
  background: var(--icp-bg-muted, #f5f7fa);
  font-size: 12px;
  color: var(--icp-text-muted, #606266);
  line-height: 1.6;
}

.interview-plan {
  padding: 8px 10px;
  border: 1px solid var(--icp-border, #dcdfe6);
  border-radius: 8px;
  max-height: 180px;
  overflow-y: auto;
}

.interview-plan h2 {
  margin: 0 0 4px;
  font-size: 13px;
}

.interview-plan__notice {
  margin: 0 0 4px;
  font-size: 12px;
  color: var(--icp-text-muted, #909399);
}

.interview-plan__list {
  margin: 0;
  padding-left: 18px;
  font-size: 12px;
  line-height: 1.6;
}

.interview-plan__item--asked {
  color: var(--icp-text-muted, #909399);
}

.interview-plan__state {
  margin-right: 6px;
  font-weight: 600;
}

.interview-page__transcript {
  flex: 1;
  min-height: 120px;
  border: 1px solid var(--icp-border, #dcdfe6);
  border-radius: 8px;
}

.answer-analysis {
  padding: 8px 10px;
  border-radius: 8px;
  background: var(--icp-bg-muted, #f5f7fa);
  font-size: 12px;
  line-height: 1.6;
}

.answer-analysis__head {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 8px;
}

.answer-analysis__verdict {
  padding: 1px 8px;
  border-radius: 999px;
  font-weight: 600;
}

.answer-analysis__verdict--success {
  background: var(--el-color-success-light-9, #f0f9eb);
  color: var(--el-color-success, #67c23a);
}

.answer-analysis__verdict--warning {
  background: var(--el-color-warning-light-9, #fdf6ec);
  color: var(--el-color-warning, #e6a23c);
}

.answer-analysis__verdict--danger {
  background: var(--el-color-danger-light-9, #fef0f0);
  color: var(--el-color-danger, #f56c6c);
}

.answer-analysis__reason {
  margin: 4px 0;
}

.answer-analysis__dims {
  margin: 0;
  padding-left: 18px;
  color: var(--icp-text-muted, #606266);
}

.interview-finished {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 10px;
  padding: 10px;
  border-radius: 8px;
  background: var(--icp-bg-muted, #f5f7fa);
  font-size: 13px;
}

.interview-finished p {
  margin: 0;
}

.interview-composer {
  display: flex;
  flex-direction: column;
  gap: 6px;
}

.interview-composer__input {
  width: 100%;
  box-sizing: border-box;
  padding: 8px;
  font-size: 13px;
  border: 1px solid var(--icp-border, #dcdfe6);
  border-radius: 8px;
  resize: vertical;
  font-family: inherit;
}

.interview-composer__actions {
  display: flex;
  gap: 8px;
}
</style>
