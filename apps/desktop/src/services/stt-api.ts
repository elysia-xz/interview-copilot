import { get, post } from './http'

/** STT 供应商与语音转写前端 API（TASK-084/085/086）。 */

export interface SttProviderSummary {
  id: number
  code: string
  name: string
  protocol: string
  baseUrl: string
  language?: string | null
  hasCredential: boolean
  keyHint?: string | null
  enabled: boolean
  isBuiltin: boolean
  sortOrder: number
  createdAt?: string
  updatedAt?: string
}

export interface VoiceSttResult {
  text: string
  language?: string | null
  durationMs?: number | null
  persisted: boolean
  utteranceId?: number | null
  providerRequestId?: string | null
}

export async function listSttProviders(): Promise<SttProviderSummary[]> {
  const data = await get<{ items: SttProviderSummary[] }>('/stt/providers')
  return data.items ?? []
}

export interface VoiceSttOptions {
  interviewId?: number | null
  providerId?: number | null
  speaker?: string
}

/**
 * 上传一轮录音并转写（TASK-085 接口）。
 *
 * 音频只在本次请求的内存中经过：不写 localStorage、不下载、不持久化；
 * 请求结束后调用方应释放 Blob 引用。
 */
export async function transcribeVoice(
  audio: Blob,
  options: VoiceSttOptions = {},
): Promise<VoiceSttResult> {
  const form = new FormData()
  const filename = audio.type.includes('ogg')
    ? 'voice.ogg'
    : audio.type.includes('wav')
      ? 'voice.wav'
      : 'voice.webm'
  form.append('audio', audio, filename)
  if (options.interviewId != null) {
    form.append('interviewId', String(options.interviewId))
  }
  if (options.providerId != null) {
    form.append('providerId', String(options.providerId))
  }
  if (options.speaker) {
    form.append('speaker', options.speaker)
  }
  return post<VoiceSttResult>('/voice/stt', form)
}
