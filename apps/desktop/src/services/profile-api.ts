import { del, get, patch, post } from './http'

/** 简历与事实相关的前端 API（TASK-069）。 */

export interface ResumeSummary {
  id: number
  title: string
  sourceType: string
  fileName?: string | null
  fileSize?: number | null
  parseStatus: string
  parseError?: string | null
  active: boolean
  createdAt: string
  updatedAt: string
  content?: string | null
}

export interface ProfileFact {
  id: number
  resumeId: number
  projectId?: number | null
  projectName?: string | null
  category: string
  content: string
  sourceType: string
  confirmStatus: string
  excerpt?: string | null
  sourceKind?: string | null
}

export interface ParseSummary {
  resumeId: number
  works: number
  projects: number
  facts: number
  replaced: boolean
}

export async function listResumes(): Promise<ResumeSummary[]> {
  const data = await get<{ items: ResumeSummary[] }>('/profile/resumes')
  return data.items ?? []
}

export async function getResume(id: number): Promise<ResumeSummary> {
  return get<ResumeSummary>(`/profile/resumes/${id}`)
}

export async function createResume(title: string, content: string): Promise<ResumeSummary> {
  return post<ResumeSummary>('/profile/resumes', { title, content })
}

/** 文件导入：渲染层 `input type=file` + FormData（ADR-023 D3，不新增 IPC 通道）。 */
export async function importResumeFile(file: File): Promise<ResumeSummary> {
  const form = new FormData()
  form.append('file', file, file.name)
  return post<ResumeSummary>('/profile/resumes/import', form)
}

export async function parseResume(id: number): Promise<ParseSummary> {
  return post<ParseSummary>(`/profile/resumes/${id}/parse`)
}

export async function deleteResume(id: number): Promise<void> {
  await del(`/profile/resumes/${id}`)
}

export async function activateResume(id: number): Promise<ResumeSummary> {
  return patch<ResumeSummary>(`/profile/resumes/${id}`, { active: true })
}

export async function listFacts(resumeId: number, confirmStatus?: string): Promise<ProfileFact[]> {
  const query = confirmStatus ? `?confirmStatus=${encodeURIComponent(confirmStatus)}` : ''
  const data = await get<{ items: ProfileFact[] }>(`/profile/resumes/${resumeId}/facts${query}`)
  return data.items ?? []
}

export async function confirmFact(id: number, status: 'CONFIRMED' | 'REJECTED'): Promise<ProfileFact> {
  return patch<ProfileFact>(`/profile/resumes/facts/${id}/confirm`, { status })
}

export async function updateFact(id: number, content: string, category?: string): Promise<ProfileFact> {
  return patch<ProfileFact>(`/profile/resumes/facts/${id}`, { content, category })
}

export async function deleteFact(id: number): Promise<void> {
  await del(`/profile/resumes/facts/${id}`)
}

/** 类别中文名（界面展示用）。 */
export const FACT_CATEGORY_LABELS: Record<string, string> = {
  RESPONSIBILITY: '个人职责',
  TECH_USAGE: '技术使用',
  DIFFICULTY: '技术难点',
  SOLUTION: '解决方案',
  RESULT: '项目成果',
  METRIC: '量化指标',
  OTHER: '其他',
}

/** 状态中文名与颜色语义（待确认高亮，提示"未经确认"）。 */
export const FACT_STATUS_META: Record<string, { label: string; type: 'warning' | 'success' | 'info' | 'danger' }> = {
  PENDING: { label: '待确认', type: 'warning' },
  CONFIRMED: { label: '已确认', type: 'success' },
  REJECTED: { label: '已拒绝', type: 'danger' },
  DELETED: { label: '已失效', type: 'info' },
}
