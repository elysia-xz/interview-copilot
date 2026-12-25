import { del, get, patch, post, put } from './http'

/** 岗位 JD 相关的前端 API（TASK-072），与后端 `/jobs` 信封契约一一对应。 */

export interface JobSummary {
  id: number
  title: string
  company?: string | null
  rawText?: string | null
  seniority?: string | null
  yearsRequired?: number | null
  domain?: string | null
  active: boolean
  parseStatus: string
  createdAt: string
  updatedAt: string
  requirementCount: number
}

export interface JobRequirement {
  id: number
  jobId: number
  category: string
  skill: string
  level?: string | null
  evidenceHint?: string | null
  confirmStatus: string
  sortOrder: number
}

export interface JobDetail {
  job: JobSummary
  requirements: JobRequirement[]
}

export interface JobInput {
  title?: string
  company?: string | null
  rawText?: string | null
  seniority?: string | null
  yearsRequired?: number | null
  domain?: string | null
}

export interface RequirementInput {
  category?: string
  skill?: string
  level?: string | null
  evidenceHint?: string | null
}

export async function listJobs(): Promise<JobSummary[]> {
  const data = await get<{ items: JobSummary[] }>('/jobs')
  return data.items ?? []
}

export async function getJob(id: number): Promise<JobDetail> {
  return get<JobDetail>(`/jobs/${id}`)
}

export async function createJob(input: JobInput): Promise<JobDetail> {
  return post<JobDetail>('/jobs', input)
}

/** 文件导入：渲染层 `input type=file` + FormData（复用 TASK-066 的上传方式，不新增 IPC）。 */
export async function importJobFile(file: File): Promise<JobDetail> {
  const form = new FormData()
  form.append('file', file, file.name)
  return post<JobDetail>('/jobs/import', form)
}

/** 触发 JD 智能解析；成功后返回包含新要求的岗位详情。 */
export async function parseJob(id: number): Promise<JobDetail> {
  return post<JobDetail>(`/jobs/${id}/parse`)
}

export async function updateJob(id: number, input: JobInput): Promise<JobDetail> {
  return put<JobDetail>(`/jobs/${id}`, input)
}

export async function deleteJob(id: number): Promise<void> {
  await del(`/jobs/${id}`)
}

export async function activateJob(id: number): Promise<JobDetail> {
  return post<JobDetail>(`/jobs/${id}/activate`)
}

export async function addRequirement(
  jobId: number,
  input: RequirementInput,
): Promise<JobRequirement> {
  return post<JobRequirement>(`/jobs/${jobId}/requirements`, input)
}

export async function updateRequirement(
  requirementId: number,
  input: RequirementInput,
): Promise<JobRequirement> {
  return put<JobRequirement>(`/jobs/requirements/${requirementId}`, input)
}

export async function confirmRequirement(
  requirementId: number,
  status: 'CONFIRMED' | 'REJECTED',
): Promise<JobRequirement> {
  return patch<JobRequirement>(`/jobs/requirements/${requirementId}/confirm`, { status })
}

export async function deleteRequirement(requirementId: number): Promise<void> {
  await del(`/jobs/requirements/${requirementId}`)
}

/** 类别中文名与顺序（界面展示用）。 */
export const REQUIREMENT_CATEGORIES: Array<{
  value: string
  label: string
  hint: string
}> = [
  { value: 'MUST', label: '必备', hint: '岗位明确要求必须具备的条件' },
  { value: 'NICE', label: '加分', hint: '优先或加分项，不应被当作门槛' },
  { value: 'EXPERIENCE', label: '经验', hint: '年限、项目或行业经验' },
  { value: 'DOMAIN', label: '领域', hint: '业务与行业知识' },
  { value: 'SOFT', label: '软技能', hint: '沟通、协作等非技术要求' },
]

export const REQUIREMENT_CATEGORY_LABELS: Record<string, string> = Object.fromEntries(
  REQUIREMENT_CATEGORIES.map((item) => [item.value, item.label]),
)

/** 解析状态中文名与颜色语义。 */
export const JOB_PARSE_STATUS_META: Record<
  string,
  { label: string; type: 'warning' | 'success' | 'danger' | 'info' }
> = {
  PENDING: { label: '待解析', type: 'info' },
  PARSED: { label: '已解析', type: 'success' },
  FAILED: { label: '解析失败', type: 'danger' },
}

/** 要求确认状态中文名与颜色语义（待确认高亮，提示需要用户复核）。 */
export const REQUIREMENT_STATUS_META: Record<
  string,
  { label: string; type: 'warning' | 'success' | 'danger' | 'info' }
> = {
  PENDING: { label: '待确认', type: 'warning' },
  CONFIRMED: { label: '已确认', type: 'success' },
  REJECTED: { label: '已拒绝', type: 'danger' },
  DELETED: { label: '已失效', type: 'info' },
}

export const SENIORITY_OPTIONS: Array<{ value: string; label: string }> = [
  { value: 'JUNIOR', label: '初级（JUNIOR）' },
  { value: 'MID', label: '中级（MID）' },
  { value: 'SENIOR', label: '高级（SENIOR）' },
  { value: 'LEAD', label: '负责人（LEAD）' },
]
