<script setup lang="ts">
import { computed, onBeforeUnmount, ref, watch } from 'vue'
import { transcribeVoice } from '../../services/stt-api'
import { setVoiceIndicator } from '../../composables/useVoiceIndicator'

/**
 * 语音输入组件（TASK-086 / ADR-025 / ADR-026）。
 *
 * 流程：用户显式点击「开始录音」→ getUserMedia({audio:true}) → MediaRecorder →
 * 暂停/继续 / 停止并转写 → 显示可编辑转写文本 → 「确认使用」才把文本交给父组件。
 *
 * 安全与隐私：
 * - 只有用户点击后才请求麦克风（不后台/常驻录音）；可见“正在录音/已暂停录音”指示；
 * - 原始音频只在内存 Blob 中，随请求上传到 `/voice/stt`（用户配置的 STT 供应商）；
 *   不写入 localStorage、不下载、不落盘；用完释放引用；
 * - 权限拒绝/无设备/不支持/STT 失败 → 可读错误提示，不崩溃，可继续用文字输入；
 * - 未确认的转写文本永远不会被提交给面试官/问答（只 emit 'confirmed'）。
 */
const props = defineProps<{
  interviewId: number
  providerId?: number | null
  /** 会话级语音开关（会话未启用/无 STT 供应商时父组件不显示本组件）。 */
  enabled?: boolean
  disabled?: boolean
}>()

const emit = defineEmits<{
  confirmed: [text: string]
}>()

type VoiceState = 'idle' | 'requesting' | 'recording' | 'paused' | 'transcribing' | 'ready' | 'error'

const state = ref<VoiceState>('idle')
const draft = ref('')
const errorMessage = ref('')
const durationMs = ref<number | null>(null)
const language = ref('')
const hasBlob = ref(false)

let stream: MediaStream | null = null
let recorder: MediaRecorder | null = null
let chunks: Blob[] = []
let audioBlob: Blob | null = null

const indicatorText = computed(() => (state.value === 'paused' ? '已暂停录音' : '正在录音'))
const isRecordingVisible = computed(() => state.value === 'recording' || state.value === 'paused')
const canConfirm = computed(() => draft.value.trim().length > 0 && state.value === 'ready')

watch(isRecordingVisible, (visible) => {
  setVoiceIndicator(visible)
})

function pickMimeType(): string | undefined {
  const candidate = 'audio/webm;codecs=opus'
  try {
    if (typeof MediaRecorder !== 'undefined' && MediaRecorder.isTypeSupported?.(candidate)) {
      return 'audio/webm'
    }
  } catch {
    // 忽略：使用浏览器默认格式
  }
  return undefined
}

function micErrorMessage(error: unknown): string {
  const name = (error as { name?: string } | null)?.name ?? ''
  if (name === 'NotAllowedError' || name === 'SecurityError' || name === 'PermissionDeniedError') {
    return '麦克风权限被拒绝，请在系统设置中允许后重试，或改用文字输入。'
  }
  if (name === 'NotFoundError' || name === 'DevicesNotFoundError') {
    return '未检测到麦克风设备，请连接麦克风或改用文字输入。'
  }
  if (name === 'NotReadableError' || name === 'TrackStartError') {
    return '麦克风正被其他程序占用，请关闭占用后重试，或改用文字输入。'
  }
  return '无法使用麦克风，请改用文字输入。'
}

function releaseStream(): void {
  if (stream) {
    try {
      stream.getTracks().forEach((track) => track.stop())
    } catch {
      // 忽略释放失败
    }
    stream = null
  }
}

function reset(): void {
  if (recorder && recorder.state !== 'inactive') {
    try {
      recorder.stop()
    } catch {
      // 忽略
    }
  }
  recorder = null
  releaseStream()
  chunks = []
  audioBlob = null
  hasBlob.value = false
  draft.value = ''
  errorMessage.value = ''
  durationMs.value = null
  language.value = ''
  state.value = 'idle'
}

function fail(message: string): void {
  releaseStream()
  recorder = null
  state.value = 'error'
  errorMessage.value = message
}

async function startRecording(): Promise<void> {
  if (state.value === 'requesting' || state.value === 'recording' || state.value === 'paused') {
    return
  }
  if (props.enabled === false) {
    return
  }
  errorMessage.value = ''
  draft.value = ''
  durationMs.value = null
  language.value = ''
  chunks = []
  audioBlob = null
  hasBlob.value = false

  const mediaDevices = typeof navigator !== 'undefined' ? navigator.mediaDevices : undefined
  if (!mediaDevices?.getUserMedia || typeof MediaRecorder === 'undefined') {
    state.value = 'error'
    errorMessage.value = '当前环境不支持麦克风录音，请改用文字输入。'
    return
  }
  state.value = 'requesting'
  try {
    // 只请求音频，不请求摄像头
    stream = await mediaDevices.getUserMedia({ audio: true })
  } catch (error) {
    state.value = 'error'
    errorMessage.value = micErrorMessage(error)
    return
  }
  try {
    const mimeType = pickMimeType()
    recorder = mimeType ? new MediaRecorder(stream, { mimeType }) : new MediaRecorder(stream)
    recorder.ondataavailable = (event: BlobEvent) => {
      if (event.data && event.data.size > 0) {
        chunks.push(event.data)
      }
    }
    recorder.start()
    state.value = 'recording'
  } catch {
    fail('无法开始录音，请改用文字输入。')
  }
}

function pauseRecording(): void {
  if (recorder && state.value === 'recording') {
    recorder.pause()
    state.value = 'paused'
  }
}

function resumeRecording(): void {
  if (recorder && state.value === 'paused') {
    recorder.resume()
    state.value = 'recording'
  }
}

async function stopAndTranscribe(): Promise<void> {
  if (!recorder || (state.value !== 'recording' && state.value !== 'paused')) {
    return
  }
  const activeRecorder = recorder
  const mimeType = activeRecorder.mimeType || 'audio/webm'
  await new Promise<void>((resolve) => {
    const previousOnStop = activeRecorder.onstop
    activeRecorder.onstop = (event: Event) => {
      previousOnStop?.call(activeRecorder, event)
      resolve()
    }
    try {
      activeRecorder.stop()
    } catch {
      resolve()
    }
  })
  releaseStream()
  recorder = null
  if (chunks.length === 0) {
    fail('未采集到音频，请重录或改用文字输入。')
    return
  }
  audioBlob = new Blob(chunks, { type: mimeType })
  chunks = []
  hasBlob.value = true
  await runTranscribe()
}

async function runTranscribe(): Promise<void> {
  if (!audioBlob) {
    return
  }
  state.value = 'transcribing'
  errorMessage.value = ''
  try {
    const result = await transcribeVoice(audioBlob, {
      interviewId: props.interviewId,
      providerId: props.providerId ?? undefined,
      speaker: 'USER',
    })
    draft.value = result.text ?? ''
    durationMs.value = result.durationMs ?? null
    language.value = result.language ?? ''
    state.value = 'ready'
  } catch (error) {
    state.value = 'error'
    const message = error instanceof Error && error.message ? error.message : '转写失败，请改用文字输入。'
    errorMessage.value = message
  }
}

function retake(): void {
  reset()
}

function discard(): void {
  reset()
}

function confirmUse(): void {
  if (!canConfirm.value) {
    return
  }
  const text = draft.value.trim()
  reset()
  emit('confirmed', text)
}

onBeforeUnmount(() => {
  setVoiceIndicator(false)
  reset()
})

defineExpose({ startRecording, pauseRecording, resumeRecording, stopAndTranscribe })
</script>

<template>
  <div class="voice-input" data-testid="voice-input">
    <div v-if="state === 'idle'" class="voice-input__row">
      <button
        type="button"
        class="voice-btn"
        data-testid="voice-start"
        :disabled="props.disabled || props.enabled === false"
        @click="startRecording"
      >
        开始录音
      </button>
      <span class="voice-input__hint">
        仅点击后请求麦克风；录音只在本次请求内存中，不保存音频。转写文本需你确认后才会填入输入框。
      </span>
    </div>

    <div v-else-if="state === 'requesting'" class="voice-input__row" role="status">
      正在请求麦克风权限…
    </div>

    <div v-else-if="isRecordingVisible" class="voice-input__recording" role="status" aria-live="polite">
      <span class="voice-recording-dot" aria-hidden="true" />
      <span class="voice-recording-text" data-testid="voice-recording-indicator">
        {{ indicatorText }}
      </span>
      <button
        v-if="state === 'recording'"
        type="button"
        class="voice-btn"
        data-testid="voice-pause"
        @click="pauseRecording"
      >
        暂停
      </button>
      <button
        v-else
        type="button"
        class="voice-btn"
        data-testid="voice-resume"
        @click="resumeRecording"
      >
        继续
      </button>
      <button
        type="button"
        class="voice-btn voice-btn--primary"
        data-testid="voice-stop"
        @click="stopAndTranscribe"
      >
        停止并转写
      </button>
    </div>

    <div v-else-if="state === 'transcribing'" class="voice-input__row" role="status">
      正在转写…（可改用文字输入）
    </div>

    <div v-else-if="state === 'ready'" class="voice-input__draft">
      <label class="voice-input__label" for="voice-draft-text">转写文本（可编辑，确认后才会填入输入框）</label>
      <textarea
        id="voice-draft-text"
        v-model="draft"
        class="voice-input__textarea"
        rows="3"
        data-testid="voice-draft"
        placeholder="转写文本为空，可重新录制或改用文字输入"
      />
      <div class="voice-input__row">
        <button type="button" class="voice-btn" data-testid="voice-retake" @click="retake">重录</button>
        <button type="button" class="voice-btn" data-testid="voice-discard" @click="discard">丢弃</button>
        <button
          type="button"
          class="voice-btn voice-btn--primary"
          data-testid="voice-confirm"
          :disabled="!canConfirm"
          @click="confirmUse"
        >
          确认使用
        </button>
        <span v-if="durationMs != null" class="voice-input__hint">
          时长 {{ Math.round(durationMs / 100) / 10 }} 秒{{ language ? ` · ${language}` : '' }}
        </span>
      </div>
    </div>

    <div v-else class="voice-input__error" role="alert" data-testid="voice-error">
      <span>{{ errorMessage || '语音输入暂不可用，请改用文字输入。' }}</span>
      <span class="voice-input__hint">可继续使用文字输入。</span>
      <button v-if="hasBlob" type="button" class="voice-btn" data-testid="voice-retry" @click="runTranscribe">
        重试转写
      </button>
      <button type="button" class="voice-btn" data-testid="voice-retake" @click="retake">重录</button>
    </div>
  </div>
</template>

<style scoped>
.voice-input {
  padding: 8px 10px;
  border: 1px solid var(--icp-border, #dcdfe6);
  border-radius: 8px;
  background: var(--icp-bg-subtle, #f8f9fb);
  font-size: 12px;
  line-height: 1.6;
}

.voice-input__row {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 8px;
}

.voice-input__hint {
  color: var(--icp-text-muted, #909399);
  font-size: 11px;
}

.voice-input__recording {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 8px;
}

.voice-recording-dot {
  width: 8px;
  height: 8px;
  border-radius: 50%;
  background: #e5484d;
  display: inline-block;
}

.voice-recording-text {
  font-weight: 600;
  color: var(--el-color-danger, #f56c6c);
}

.voice-btn {
  padding: 4px 10px;
  font-size: 12px;
  border: 1px solid var(--icp-border, #dcdfe6);
  border-radius: 6px;
  background: var(--icp-bg, #fff);
  color: var(--icp-text, #303133);
  cursor: pointer;
}

.voice-btn:disabled {
  opacity: 0.55;
  cursor: not-allowed;
}

.voice-btn--primary {
  border-color: var(--el-color-primary, #409eff);
  background: var(--el-color-primary, #409eff);
  color: #fff;
}

.voice-input__draft {
  display: flex;
  flex-direction: column;
  gap: 6px;
}

.voice-input__label {
  color: var(--icp-text-muted, #606266);
  font-size: 11px;
}

.voice-input__textarea {
  width: 100%;
  box-sizing: border-box;
  padding: 6px 8px;
  font-size: 13px;
  border: 1px solid var(--icp-border, #dcdfe6);
  border-radius: 6px;
  resize: vertical;
  font-family: inherit;
}

.voice-input__error {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 8px;
  color: var(--el-color-danger, #f56c6c);
}
</style>
