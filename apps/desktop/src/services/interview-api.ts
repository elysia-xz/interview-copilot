import { get, post } from './http'
import type { PersistedMessage } from '../composables/useSseChat'

/** 双角色面试相关前端 API（TASK-083，对应 TASK-081/082 的后端端点）。 */

export interface RoleLabels {
  user: string
  assistant: string
}

export interface InterviewSession {
  id: number
  sessionId: number
  title?: string
  scene?: string
  promptCode?: string
  mode: string
  userRole: string
  aiPersona: string
  roleLabels: RoleLabels
  transcriptRetention: string
  voiceEnabled: boolean
  /** V8 / TASK-084：本场使用的 STT 供应商。 */
  sttProviderId?: number | null
  resumeId?: number | null
  jobId?: number | null
  answerMode?: string | null
  difficulty?: string | null
  plannedTurns?: number | null
  status: string
  startedAt?: string
  endedAt?: string | null
}

export interface InterviewCreateInput {
  title?: string
  mode?: string
  userRole: string
  transcriptRetention: string
  resumeId?: number
  jobId?: number
  plannedTurns?: number
  sttProviderId?: number
  /** 会话级语音开关（默认 false；仅用户显式选择 STT 供应商并开启语音时 true）。 */
  voiceEnabled?: boolean
}

export interface InterviewPlanItem {
  turnNo: number
  requirementId?: number | null
  category?: string | null
  skill?: string | null
  status?: string | null
  priorityLevel?: string | null
  theme?: string | null
  factIds?: number[]
  question: string
  asked: boolean
}

export interface InterviewPlan {
  configuredTurns: number
  totalTurns: number
  items: InterviewPlanItem[]
  notice?: string | null
}

export interface AnswerAnalysis {
  verdict: string
  correctness: string
  depth: string
  authenticity: string
  tradeoff: string
  reason: string
  referencedFactIds?: number[]
}

export interface InterviewNext {
  kind: 'QUESTION' | 'FOLLOW_UP' | 'CORRECTION' | 'FINISHED' | string
  question?: string
  turnNo: number
  followUpNo: number
  followUpLimit: number
  finished: boolean
  topic?: InterviewPlanItem | null
  plan: InterviewPlan
  analysis?: AnswerAnalysis | null
  notice?: string | null
}

export interface InterviewAnswerResult {
  turnNo: number
  followUpNo: number
  analysis: AnswerAnalysis
  followUpExpected: boolean
  followUpLimit: number
  notice?: string | null
}

export interface InterviewFinishResult {
  id: number
  sessionId: number
  status: string
  transcriptRetention: string
  transcriptDeleted: boolean
  endedAt?: string | null
}

export interface InterviewRoleOption {
  value: 'CANDIDATE' | 'INTERVIEWER'
  label: string
  hint: string
}

export const INTERVIEW_ROLE_OPTIONS: InterviewRoleOption[] = [
  {
    value: 'CANDIDATE',
    label: '我（候选人）',
    hint: 'AI 面试官按计划提问、追问或纠偏，我来作答。',
  },
  {
    value: 'INTERVIEWER',
    label: '我（面试官）',
    hint: '我提问，AI 只扮演我本人回答（不会编造经历）。',
  },
]

export const INTERVIEW_RETENTION_OPTIONS = [
  {
    value: 'DISCARD',
    label: '不保存（默认）',
    hint: '结束后删除本场会话与消息，数据库不留记录。',
  },
  {
    value: 'SAVE',
    label: '保存本场记录',
    hint: '结束后保留会话与消息，便于回看。',
  },
] as const

/** 回答判定展示文案（与后端 CLEAR/VAGUE/WRONG 对齐）。 */
export const VERDICT_META: Record<
  string,
  { label: string; tone: 'success' | 'warning' | 'danger' | 'info'; hint: string }
> = {
  CLEAR: { label: '清晰', tone: 'success', hint: '回答具体，面试官会推进下一题。' },
  VAGUE: { label: '偏含糊', tone: 'warning', hint: '面试官会继续追问，直到答出细节或达到追问上限。' },
  WRONG: { label: '需纠偏', tone: 'danger', hint: '回答与已确认资料不一致，面试官会先纠偏。' },
}

/** 四维判定字段的中文标签。 */
export const DIMENSION_LABELS: Record<string, Record<string, string>> = {
  correctness: {
    OK: '与主题一致',
    CONTRADICTION: '与已确认资料矛盾',
    UNKNOWN: '未提及主题要点',
  },
  depth: {
    SHALLOW: '偏浅',
    ADEQUATE: '充分',
  },
  authenticity: {
    GROUNDED: '有已确认资料支撑',
    UNVERIFIED: '缺少资料支撑',
    NOT_APPLICABLE: '无对应证据',
  },
  tradeoff: {
    PRESENT: '提及取舍',
    MISSING: '未提及取舍',
  },
}

/** 维度字段名 → 中文名。 */
export const DIMENSION_NAMES: Record<string, string> = {
  correctness: '正确性',
  depth: '深度',
  authenticity: '真实性',
  tradeoff: '取舍',
}

export async function createInterviewSession(input: InterviewCreateInput): Promise<InterviewSession> {
  const body: Record<string, unknown> = {
    mode: input.mode ?? 'MOCK_INTERVIEW',
    userRole: input.userRole,
    transcriptRetention: input.transcriptRetention,
  }
  if (input.title) {
    body.title = input.title
  }
  if (input.resumeId != null) {
    body.resumeId = input.resumeId
  }
  if (input.jobId != null) {
    body.jobId = input.jobId
  }
  if (input.plannedTurns != null) {
    body.plannedTurns = input.plannedTurns
  }
  if (input.sttProviderId != null) {
    body.sttProviderId = input.sttProviderId
    body.voiceEnabled = input.voiceEnabled !== false
  }
  return post<InterviewSession>('/interview/sessions', body)
}

export async function getInterviewSession(id: number): Promise<InterviewSession> {
  return get<InterviewSession>(`/interview/sessions/${encodeURIComponent(id)}`)
}

export async function nextInterviewQuestion(id: number): Promise<InterviewNext> {
  return post<InterviewNext>(`/interview/sessions/${encodeURIComponent(id)}/next`, {})
}

export async function submitInterviewAnswer(
  id: number,
  answer: string,
): Promise<InterviewAnswerResult> {
  return post<InterviewAnswerResult>(`/interview/sessions/${encodeURIComponent(id)}/answers`, {
    answer,
  })
}

export async function finishInterview(id: number): Promise<InterviewFinishResult> {
  return post<InterviewFinishResult>(`/interview/sessions/${encodeURIComponent(id)}/finish`, {})
}

// ---------- TASK-088/089/090：评价、报告、历史与对比 ----------

export interface EvaluationDimensionResult {
  dimension: string
  label: string
  score?: number
  rationale?: string | null
  quote?: string | null
}

export interface InterviewEvaluation {
  interviewId: number
  userRole: string
  evaluatedMessageRole: string
  evaluatedSpeaker: string
  turnNo: number
  dimensions: EvaluationDimensionResult[]
  refused: boolean
  notice?: string | null
}

export interface TrainingReport {
  interviewId: number
  title?: string | null
  userRole: string
  status: string
  evaluatedTurns: number
  empty: boolean
  notice?: string | null
  evaluations: Array<{ turnNo: number; dimensions: EvaluationDimensionResult[] }>
  blindSpots: Array<{
    topic: string
    dimension: string
    score?: number | null
    evidence?: string | null
    reason?: string | null
  }>
  gaps: Array<{ topic: string; reason?: string | null }>
  suggestions: Array<{ order: number; topic: string; action: string; reason?: string | null }>
  nextRound: Array<{ order: number; topic: string; reason?: string | null }>
}

export interface TrainingHistoryItem {
  interviewId: number
  title?: string | null
  userRole: string
  status: string
  transcriptRetention?: string | null
  startedAt?: string | null
  endedAt?: string | null
  evaluatedTurns: number
  hasReport: boolean
}

export interface TrainingComparison {
  leftId: number
  rightId: number
  left: TrainingReport
  right: TrainingReport
  notice?: string | null
}

export async function evaluateInterview(id: number): Promise<InterviewEvaluation> {
  return post<InterviewEvaluation>(`/interview/sessions/${encodeURIComponent(id)}/evaluations`, {})
}

export async function getTrainingReport(id: number): Promise<TrainingReport> {
  return get<TrainingReport>(`/interview/sessions/${encodeURIComponent(id)}/report`)
}

export async function listTrainingHistory(): Promise<TrainingHistoryItem[]> {
  const data = await get<{ items: TrainingHistoryItem[] }>('/interview/sessions')
  return data.items ?? []
}

export async function compareTraining(leftId: number, rightId: number): Promise<TrainingComparison> {
  return get<TrainingComparison>(
    `/interview/sessions/compare?left=${encodeURIComponent(leftId)}&right=${encodeURIComponent(rightId)}`,
  )
}

/** 读取某 chat_session 的历史消息（两角色工作台恢复用）。 */
export async function listInterviewMessages(sessionId: number): Promise<PersistedMessage[]> {
  const data = await get<{ items: PersistedMessage[] }>(
    `/chat/sessions/${encodeURIComponent(sessionId)}/messages`,
  )
  return data.items ?? []
}
