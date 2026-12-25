import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { flushPromises, mount } from '@vue/test-utils'
import { nextTick } from 'vue'
import { resetEndpointCache, setEndpointProvider } from '../src/services/http'
import { setVoiceIndicator, voiceIndicatorVisible } from '../src/composables/useVoiceIndicator'

/**
 * UT-VOICE-UI-001：语音输入组件（TASK-086）。
 *
 * 覆盖：显式点击才请求麦克风（仅 audio）、可见录音指示（含标题栏）、暂停/继续、
 * 停止并转写、转写文本可编辑、只有确认后才 emit、重录/丢弃、权限拒绝/无设备/STT 失败降级。
 */

class FakeMediaRecorder {
  static isTypeSupported = (type: string) => type.startsWith('audio/')
  state: 'inactive' | 'recording' | 'paused' = 'inactive'
  mimeType = 'audio/webm'
  ondataavailable: ((event: { data: Blob }) => void) | null = null
  onstop: ((event: Event) => void) | null = null
  static instances: FakeMediaRecorder[] = []

  constructor(
    public stream: MediaStream,
    public options?: { mimeType?: string },
  ) {
    FakeMediaRecorder.instances.push(this)
  }

  start(): void {
    this.state = 'recording'
  }

  pause(): void {
    this.state = 'paused'
  }

  resume(): void {
    this.state = 'recording'
  }

  stop(): void {
    this.state = 'inactive'
    this.ondataavailable?.({ data: new Blob(['\u001aEfake-audio-bytes'], { type: 'audio/webm' }) })
    this.onstop?.(new Event('stop'))
  }
}

const stopTrack = vi.fn()
const getUserMedia = vi.fn()

function installMediaMocks(): void {
  getUserMedia.mockResolvedValue({
    getTracks: () => [{ stop: stopTrack }],
  })
  Object.defineProperty(globalThis.navigator, 'mediaDevices', {
    value: { getUserMedia },
    configurable: true,
  })
  vi.stubGlobal('MediaRecorder', FakeMediaRecorder)
}

function envelope(data: unknown): Response {
  return new Response(JSON.stringify({ success: true, data }), {
    status: 200,
    headers: { 'Content-Type': 'application/json' },
  })
}

function errorEnvelope(status: number, code: string, message: string): Response {
  return new Response(
    JSON.stringify({ success: false, error: { code, message, details: {} }, traceId: 't' }),
    { status, headers: { 'Content-Type': 'application/json' } },
  )
}

async function mountVoice() {
  const VoiceInput = (await import('../src/components/interview/VoiceInput.vue')).default
  return mount(VoiceInput, {
    props: { interviewId: 10, providerId: 5, enabled: true },
  })
}

async function click(selector: string, wrapper: Awaited<ReturnType<typeof mountVoice>>) {
  const button = wrapper.find(selector)
  expect(button.exists(), `missing ${selector}`).toBe(true)
  await button.trigger('click')
  await flushPromises()
  await nextTick()
}

describe('UT-VOICE-UI-001 语音输入组件', () => {
  let fetchMock: ReturnType<typeof vi.fn>

  beforeEach(() => {
    FakeMediaRecorder.instances = []
    stopTrack.mockClear()
    getUserMedia.mockReset()
    installMediaMocks()
    setVoiceIndicator(false)
    setEndpointProvider(async () => ({ baseUrl: 'http://127.0.0.1:1/api/v1', token: 't' }))
    fetchMock = vi.fn(async () =>
      envelope({
        text: '请介绍 Redis 缓存经验',
        language: 'zh',
        durationMs: 2500,
        persisted: false,
      }),
    )
    vi.stubGlobal('fetch', fetchMock)
  })

  afterEach(() => {
    setVoiceIndicator(false)
    vi.unstubAllGlobals()
    vi.restoreAllMocks()
    resetEndpointCache()
  })

  it('初始只显示开始录音；点击后才请求麦克风（仅 audio）并显示可见录音指示', async () => {
    const wrapper = await mountVoice()
    expect(getUserMedia).not.toHaveBeenCalled()
    expect(wrapper.find('[data-testid="voice-start"]').exists()).toBe(true)
    expect(wrapper.find('[data-testid="voice-recording-indicator"]').exists()).toBe(false)
    expect(voiceIndicatorVisible.value).toBe(false)

    await click('[data-testid="voice-start"]', wrapper)

    expect(getUserMedia).toHaveBeenCalledTimes(1)
    expect(getUserMedia).toHaveBeenCalledWith({ audio: true })
    expect(FakeMediaRecorder.instances).toHaveLength(1)
    expect(FakeMediaRecorder.instances[0].state).toBe('recording')
    expect(wrapper.find('[data-testid="voice-recording-indicator"]').text()).toBe('正在录音')
    expect(voiceIndicatorVisible.value).toBe(true)
    expect(wrapper.emitted('confirmed')).toBeUndefined()
    expect(fetchMock).not.toHaveBeenCalled()
  })

  it('暂停/继续：调用 MediaRecorder.pause/resume，指示持续可见并说明已暂停', async () => {
    const wrapper = await mountVoice()
    await click('[data-testid="voice-start"]', wrapper)
    const recorder = FakeMediaRecorder.instances[0]

    await click('[data-testid="voice-pause"]', wrapper)
    expect(recorder.state).toBe('paused')
    expect(wrapper.find('[data-testid="voice-recording-indicator"]').text()).toBe('已暂停录音')
    expect(voiceIndicatorVisible.value).toBe(true)

    await click('[data-testid="voice-resume"]', wrapper)
    expect(recorder.state).toBe('recording')
    expect(wrapper.find('[data-testid="voice-recording-indicator"]').text()).toBe('正在录音')
  })

  it('停止并转写：上传 FormData 到 /voice/stt；文本可编辑；只有「确认使用」才 emit', async () => {
    const wrapper = await mountVoice()
    await click('[data-testid="voice-start"]', wrapper)
    await click('[data-testid="voice-stop"]', wrapper)

    expect(stopTrack).toHaveBeenCalled()
    expect(voiceIndicatorVisible.value).toBe(false)
    expect(fetchMock).toHaveBeenCalledTimes(1)
    const [url, init] = fetchMock.mock.calls[0] as [string, RequestInit]
    expect(url).toContain('/voice/stt')
    expect(init.method).toBe('POST')
    const body = init.body as FormData
    expect(body).toBeInstanceOf(FormData)
    expect(body.get('interviewId')).toBe('10')
    expect(body.get('providerId')).toBe('5')
    expect(body.get('speaker')).toBe('USER')
    const audio = body.get('audio')
    expect(audio).toBeTruthy()
    expect((audio as File).name).toBe('voice.webm')

    // 转写结果只是草稿：未确认前不 emit、不提交
    const draft = wrapper.find('[data-testid="voice-draft"]')
    expect(draft.exists()).toBe(true)
    expect((draft.element as HTMLTextAreaElement).value).toBe('请介绍 Redis 缓存经验')
    expect(wrapper.emitted('confirmed')).toBeUndefined()

    // 编辑后仍是草稿
    await draft.setValue('我负责 Redis 缓存重构，使用分布式锁')
    expect(wrapper.emitted('confirmed')).toBeUndefined()

    await wrapper.find('[data-testid="voice-confirm"]').trigger('click')
    expect(wrapper.emitted('confirmed')).toEqual([['我负责 Redis 缓存重构，使用分布式锁']])
    // 确认后组件复位，可再次录音
    expect(wrapper.find('[data-testid="voice-start"]').exists()).toBe(true)
    expect(fetchMock).toHaveBeenCalledTimes(1)
  })

  it('丢弃与重录不会 emit confirmed', async () => {
    const wrapper = await mountVoice()
    await click('[data-testid="voice-start"]', wrapper)
    await click('[data-testid="voice-stop"]', wrapper)
    await wrapper.find('[data-testid="voice-discard"]').trigger('click')
    expect(wrapper.find('[data-testid="voice-draft"]').exists()).toBe(false)
    expect(wrapper.find('[data-testid="voice-start"]').exists()).toBe(true)
    expect(wrapper.emitted('confirmed')).toBeUndefined()

    await click('[data-testid="voice-start"]', wrapper)
    await click('[data-testid="voice-stop"]', wrapper)
    await wrapper.find('[data-testid="voice-retake"]').trigger('click')
    expect(wrapper.find('[data-testid="voice-draft"]').exists()).toBe(false)
    expect(wrapper.emitted('confirmed')).toBeUndefined()
  })

  it('权限被拒绝：提示可读，不崩溃，不转写，可用重录/文字输入', async () => {
    getUserMedia.mockRejectedValueOnce(
      Object.assign(new Error('denied'), { name: 'NotAllowedError' }),
    )
    const wrapper = await mountVoice()
    await click('[data-testid="voice-start"]', wrapper)

    expect(wrapper.find('[data-testid="voice-error"]').text()).toContain('麦克风权限被拒绝')
    expect(wrapper.find('[data-testid="voice-error"]').text()).toContain('文字输入')
    expect(voiceIndicatorVisible.value).toBe(false)
    expect(fetchMock).not.toHaveBeenCalled()
    expect(wrapper.emitted('confirmed')).toBeUndefined()
    expect(wrapper.find('[data-testid="voice-retake"]').exists()).toBe(true)
  })

  it('没有麦克风设备：提示未检测到设备', async () => {
    getUserMedia.mockRejectedValueOnce(
      Object.assign(new Error('no device'), { name: 'NotFoundError' }),
    )
    const wrapper = await mountVoice()
    await click('[data-testid="voice-start"]', wrapper)
    expect(wrapper.find('[data-testid="voice-error"]').text()).toContain('未检测到麦克风设备')
    expect(fetchMock).not.toHaveBeenCalled()
  })

  it('STT 失败：显示可读错误、可重试转写、不 emit', async () => {
    fetchMock.mockResolvedValueOnce(
      errorEnvelope(504, 'AI_PROVIDER_TIMEOUT', 'STT 转写超时（超过 30000 ms），可改用文字输入'),
    )
    const wrapper = await mountVoice()
    await click('[data-testid="voice-start"]', wrapper)
    await click('[data-testid="voice-stop"]', wrapper)

    expect(wrapper.find('[data-testid="voice-error"]').text()).toContain('STT 转写超时')
    expect(wrapper.find('[data-testid="voice-error"]').text()).toContain('可继续使用文字输入')
    expect(wrapper.find('[data-testid="voice-retry"]').exists()).toBe(true)
    expect(wrapper.emitted('confirmed')).toBeUndefined()

    // 重试成功后可编辑并确认
    fetchMock.mockResolvedValueOnce(envelope({ text: '重试后的转写', persisted: false }))
    await wrapper.find('[data-testid="voice-retry"]').trigger('click')
    await flushPromises()
    expect((wrapper.find('[data-testid="voice-draft"]').element as HTMLTextAreaElement).value).toBe(
      '重试后的转写',
    )
  })

  it('卸载时停止音轨并关闭录音指示', async () => {
    const wrapper = await mountVoice()
    await click('[data-testid="voice-start"]', wrapper)
    expect(voiceIndicatorVisible.value).toBe(true)
    wrapper.unmount()
    expect(stopTrack).toHaveBeenCalled()
    expect(voiceIndicatorVisible.value).toBe(false)
  })

  it('语音总开关默认关闭，设置默认值存在', async () => {
    const { DEFAULT_SETTINGS, SETTING_DEFAULTS } = await import('../src/stores/settings')
    expect(DEFAULT_SETTINGS['privacy.voiceInputEnabled']).toBe(false)
    expect(SETTING_DEFAULTS['privacy.voiceInputEnabled']).toBe('false')
  })

  it('标题栏在录音期间显示“正在录音”，结束后隐藏', async () => {
    const AppTitleBar = (await import('../src/components/common/AppTitleBar.vue')).default
    const wrapper = mount(AppTitleBar, { global: { stubs: { ElButton: true } } })
    await flushPromises()
    expect(wrapper.find('[data-testid="titlebar-recording"]').exists()).toBe(false)
    setVoiceIndicator(true)
    await nextTick()
    expect(wrapper.find('[data-testid="titlebar-recording"]').text()).toBe('正在录音')
    setVoiceIndicator(false)
    await nextTick()
    expect(wrapper.find('[data-testid="titlebar-recording"]').exists()).toBe(false)
  })
})
