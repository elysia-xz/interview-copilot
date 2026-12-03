/**
 * 供应商与模型 API 封装（TASK-049）。
 *
 * 集中管理端点路径与类型，避免视图层散落字符串。
 * 安全约定：**API Key 只写不读**——本模块的所有响应类型都不含明文 Key 字段。
 */

import { del, get, post, put } from './http'

export type ProviderProtocol = 'OPENAI_COMPATIBLE' | 'ANTHROPIC' | 'GEMINI'

/** 供应商（响应）。 */
export interface ProviderDto {
  id: number
  code: string
  name: string
  protocol: ProviderProtocol
  baseUrl: string
  /** 形如 `1234`（末四位），无凭据时为 undefined。 */
  keyHint?: string
  hasCredential: boolean
  extraHeaders?: Record<string, string>
  enabled: boolean
  isBuiltin: boolean
  sortOrder: number
  modelCount: number
  createdAt?: string
  updatedAt?: string
}

/** 新增供应商请求（`apiKey` 只写）。 */
export interface ProviderCreateInput {
  code: string
  name: string
  protocol: ProviderProtocol
  baseUrl: string
  apiKey?: string
  extraHeaders?: Record<string, string>
  enabled?: boolean
  sortOrder?: number
}

/** 更新供应商请求：`apiKey` 为空/缺省表示**不覆盖**原凭据。 */
export type ProviderUpdateInput = Partial<Omit<ProviderCreateInput, 'code'>> & {
  code?: string
}

/** 连通性测试结果。 */
export interface ProviderProbeResult {
  ok: boolean
  latencyMs: number
  models?: string[]
}

/** 模型（单供应商维度）。 */
export interface ModelDto {
  id: number
  providerId: number
  modelKey: string
  displayName: string
  contextWindow?: number | null
  maxOutputTokens?: number | null
  supportsStream: boolean
  supportsReasoning: boolean
  defaultTemperature: number
  isDefault: boolean
  enabled: boolean
  sortOrder?: number
}

export interface ModelInput {
  modelKey: string
  displayName: string
  contextWindow?: number | null
  maxOutputTokens?: number | null
  supportsStream?: boolean
  supportsReasoning?: boolean
  defaultTemperature?: number
  isDefault?: boolean
  enabled?: boolean
  sortOrder?: number
}

/** 模型同步结果。 */
export interface ModelSyncResult {
  imported: number
  updated: number
  items: ModelDto[]
}

export async function listProviders(): Promise<ProviderDto[]> {
  const data = await get<{ items: ProviderDto[] }>('/providers')
  return data.items ?? []
}

export async function createProvider(input: ProviderCreateInput): Promise<ProviderDto> {
  return post<ProviderDto>('/providers', input)
}

export async function updateProvider(id: number, input: ProviderUpdateInput): Promise<ProviderDto> {
  return put<ProviderDto>(`/providers/${id}`, input)
}

export async function deleteProvider(id: number): Promise<void> {
  await del<{ id: number }>(`/providers/${id}`)
}

export async function testProvider(id: number): Promise<ProviderProbeResult> {
  return post<ProviderProbeResult>(`/providers/${id}/test`, {})
}

export async function listProviderModels(providerId: number): Promise<ModelDto[]> {
  const data = await get<{ items: ModelDto[] }>(`/providers/${providerId}/models`)
  return data.items ?? []
}

export async function createModel(providerId: number, input: ModelInput): Promise<ModelDto> {
  return post<ModelDto>(`/providers/${providerId}/models`, input)
}

export async function updateModel(id: number, input: Partial<ModelInput>): Promise<ModelDto> {
  return put<ModelDto>(`/models/${id}`, input)
}

export async function deleteModel(id: number): Promise<void> {
  await del<{ id: number }>(`/models/${id}`)
}

export async function syncModels(providerId: number): Promise<ModelSyncResult> {
  return post<ModelSyncResult>(`/providers/${providerId}/models/sync`, {})
}

/**
 * 供应商表单校验（与后端 `ProviderCreateRequest` 规则对齐）。
 *
 * 返回字段级错误，便于在表单里定位。
 */
export interface FieldError {
  field: string
  message: string
}

const CODE_PATTERN = /^[a-z0-9][a-z0-9-]*$/

export function validateProviderForm(input: {
  code?: string
  name: string
  protocol: string
  baseUrl: string
  /** 是否处于"新增"场景（新增时 code 必填）。 */
  requireCode: boolean
}): FieldError[] {
  const errors: FieldError[] = []

  if (input.requireCode) {
    const code = (input.code ?? '').trim()
    if (!code) {
      errors.push({ field: 'code', message: 'code 不能为空' })
    } else if (code.length < 2 || code.length > 32) {
      errors.push({ field: 'code', message: 'code 长度需在 2–32 之间' })
    } else if (!CODE_PATTERN.test(code)) {
      errors.push({
        field: 'code',
        message: 'code 只允许小写字母、数字与连字符，且以字母或数字开头',
      })
    }
  }

  const name = (input.name ?? '').trim()
  if (!name) {
    errors.push({ field: 'name', message: '名称不能为空' })
  } else if (name.length > 64) {
    errors.push({ field: 'name', message: '名称最长 64 个字符' })
  }

  if (!['OPENAI_COMPATIBLE', 'ANTHROPIC', 'GEMINI'].includes(input.protocol)) {
    errors.push({ field: 'protocol', message: 'protocol 取值非法' })
  }

  const baseUrl = (input.baseUrl ?? '').trim()
  if (baseUrl.length > 512) {
    errors.push({ field: 'baseUrl', message: 'baseUrl 过长' })
  } else if (baseUrl && !/^https?:\/\//i.test(baseUrl)) {
    errors.push({ field: 'baseUrl', message: 'baseUrl 需以 http:// 或 https:// 开头' })
  }

  return errors
}

/** 模型表单校验（温度 0–2，与后端 `@DecimalMin/@DecimalMax` 对齐）。 */
export function validateModelForm(input: {
  modelKey: string
  displayName: string
  defaultTemperature?: number
}): FieldError[] {
  const errors: FieldError[] = []
  if (!(input.modelKey ?? '').trim()) {
    errors.push({ field: 'modelKey', message: 'modelKey 不能为空' })
  } else if (input.modelKey.length > 128) {
    errors.push({ field: 'modelKey', message: 'modelKey 过长' })
  }
  if (!(input.displayName ?? '').trim()) {
    errors.push({ field: 'displayName', message: '显示名不能为空' })
  } else if (input.displayName.length > 128) {
    errors.push({ field: 'displayName', message: '显示名过长' })
  }
  const temperature = input.defaultTemperature
  if (temperature != null && (temperature < 0 || temperature > 2)) {
    errors.push({ field: 'defaultTemperature', message: '温度需在 0–2 之间' })
  }
  return errors
}

/** Key 掩码文案（任何位置都不出现明文）。 */
export function keyMaskLabel(provider: Pick<ProviderDto, 'hasCredential' | 'keyHint'>): string {
  if (!provider.hasCredential) {
    return '未配置 Key'
  }
  return provider.keyHint ? `已配置 Key（末四位 ${provider.keyHint}）` : '已配置 Key'
}
