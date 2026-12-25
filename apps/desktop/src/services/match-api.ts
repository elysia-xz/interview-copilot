import { get, post } from './http'

/** 简历 × 岗位匹配相关的前端 API（TASK-074）。 */

export interface MatchItem {
  requirementId: number
  category: string
  skill: string
  level?: string | null
  evidenceHint?: string | null
  status: string
  factIds: number[]
  gapQuestion?: string | null
  evidenceScore?: number | null
}

export interface MatchSummary {
  total: number
  matched: number
  partiallyMatched: number
  notEvidenced: number
  needsConfirmation: number
  userConfirmedGap: number
}

export interface FocusItem {
  requirementId: number
  category: string
  skill: string
  status: string
  factIds: number[]
  priority: number
  priorityLevel: string
  theme: string
  reason: string
  suggestedQuestion: string
}

export interface MatchAnalysis {
  resumeId: number
  jobId: number
  items: MatchItem[]
  summary: MatchSummary
  focus: FocusItem[]
  focusNotice?: string | null
}

/** 重新计算并持久化匹配结果（确定性引擎，不调用模型）。 */
export async function analyzeMatch(resumeId: number, jobId: number): Promise<MatchAnalysis> {
  return post<MatchAnalysis>('/matching/analyze', { resumeId, jobId })
}

/** 读取最近一次已保存的匹配结果；无结果时后端返回 MATCH_NOT_READY（404）。 */
export async function getLatestMatch(resumeId: number, jobId: number): Promise<MatchAnalysis> {
  return get<MatchAnalysis>(
    `/matching?resumeId=${encodeURIComponent(resumeId)}&jobId=${encodeURIComponent(jobId)}`,
  )
}

/** 五状态展示元数据（不展示百分比/分数）。 */
export const MATCH_STATUS_META: Record<
  string,
  { label: string; type: 'success' | 'warning' | 'danger' | 'info'; hint: string }
> = {
  MATCHED: {
    label: '有证据',
    type: 'success',
    hint: '岗位要求已有已确认的事实证据。',
  },
  PARTIALLY_MATCHED: {
    label: '部分匹配',
    type: 'warning',
    hint: '资料中提到相关技能，但缺少具体场景或结果。',
  },
  NOT_EVIDENCED: {
    label: '资料中未找到证据',
    type: 'info',
    hint: '资料中尚未找到该项经历证据，不代表能力判断。',
  },
  NEEDS_CONFIRMATION: {
    label: '待确认',
    type: 'warning',
    hint: '有相关事实但尚未确认，请先到「个人资料」确认。',
  },
  USER_CONFIRMED_GAP: {
    label: '已确认缺口',
    type: 'danger',
    hint: '相关经历已被你标记为不属实。',
  },
}

/** 面试重点优先级等级（不展示分数/百分比）。 */
export const FOCUS_PRIORITY_LABELS: Record<string, string> = {
  HIGH: '高',
  MEDIUM: '中',
  LOW: '低',
}
