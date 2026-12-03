import { defineStore } from 'pinia'
import { computed, ref } from 'vue'
import { get } from '../services/http'
import {
  createModel,
  createProvider,
  deleteModel,
  deleteProvider,
  listProviderModels,
  syncModels,
  testProvider,
  updateModel,
  updateProvider,
  type ModelInput,
  type ProviderDto,
  type ProviderCreateInput,
  type ProviderUpdateInput,
} from '../services/provider-api'
import { ApiError } from '../services/http'

/**
 * 供应商与模型（TASK-010 骨架；TASK-017/018 接入；TASK-038 增加聚合模型与默认模型联动）。
 */

/**
 * 供应商摘要。
 *
 * 直接复用 API 层类型，避免"store 类型缺字段、视图要另行转换"的重复定义
 * （TASK-049 曾因 store 类型缺 `isBuiltin` 导致视图赋值报错）。
 */
export type ProviderSummary = ProviderDto

/** 聚合模型视图（`GET /models` 返回，带供应商信息）。 */
export interface AggregatedModel {
  id: number
  providerId: number
  providerCode: string
  providerName: string
  protocol: string
  modelKey: string
  displayName: string
  contextWindow?: number | null
  supportsStream?: boolean
  supportsReasoning?: boolean
  defaultTemperature?: number
  isDefault?: boolean
  enabled: boolean
  sortOrder?: number
}

/** 选择器用的分组结构。 */
export interface ModelGroup {
  providerId: number
  providerName: string
  providerCode: string
  models: AggregatedModel[]
}

export const useProviderStore = defineStore('provider', () => {
  const providers = ref<ProviderSummary[]>([])
  const models = ref<AggregatedModel[]>([])
  const loading = ref(false)
  const error = ref<ApiError | null>(null)
  /** 默认选择（来自设置项 ai.defaultProviderId/ai.defaultModelKey）。 */
  const defaultProviderId = ref<number | null>(null)
  const defaultModelKey = ref<string | null>(null)

  /** 按供应商分组的启用模型（禁用供应商/禁用的模型已被后端过滤）。 */
  const groupedModels = computed<ModelGroup[]>(() => {
    const groups = new Map<number, ModelGroup>()
    for (const model of models.value) {
      if (!model.enabled) {
        continue
      }
      let group = groups.get(model.providerId)
      if (!group) {
        group = {
          providerId: model.providerId,
          providerName: model.providerName,
          providerCode: model.providerCode,
          models: [],
        }
        groups.set(model.providerId, group)
      }
      group.models.push(model)
    }
    return Array.from(groups.values())
  })

  /** 是否有任何可用模型。 */
  const hasAvailableModel = computed(() => groupedModels.value.length > 0)

  /** 默认模型（设置项指向的模型仍可用时返回它）。 */
  const resolvedDefault = computed<AggregatedModel | null>(() => {
    const all = groupedModels.value.flatMap((group) => group.models)
    if (defaultProviderId.value != null && defaultModelKey.value) {
      const match = all.find(
        (model) =>
          model.providerId === defaultProviderId.value && model.modelKey === defaultModelKey.value,
      )
      if (match) {
        return match
      }
    }
    // 设置项无效/未设置：退回"模型自带 isDefault"或第一个可用模型（不改设置，仅提示）
    return all.find((model) => model.isDefault) ?? all[0] ?? null
  })

  /** 设置项是否确实指向一个可用模型（用于"未设置默认"提示）。 */
  const defaultIsConfigured = computed(() => {
    if (defaultProviderId.value == null || !defaultModelKey.value) {
      return false
    }
    return groupedModels.value
      .flatMap((group) => group.models)
      .some(
        (model) =>
          model.providerId === defaultProviderId.value && model.modelKey === defaultModelKey.value,
      )
  })

  /**
   * 加载供应商（含凭据状态）与聚合模型。
   *
   * @param options.withDefaults 是否同时读取默认模型设置（问答页需要，供应商页不需要）
   */
  async function load(options: { withDefaults?: boolean } = {}): Promise<void> {
    loading.value = true
    error.value = null
    try {
      const [providerData, modelData] = await Promise.all([
        get<{ items: ProviderSummary[] }>('/providers'),
        get<{ items: AggregatedModel[] }>('/models?enabledOnly=true'),
      ])
      providers.value = providerData.items ?? []
      models.value = modelData.items ?? []

      if (options.withDefaults) {
        await loadDefaults()
      }
    } catch (e) {
      error.value = e instanceof ApiError ? e : new ApiError('COMMON_NETWORK_ERROR', '加载模型失败')
      throw e
    } finally {
      loading.value = false
    }
  }

  /** 读取 `ai.defaultProviderId` / `ai.defaultModelKey`（失败不阻塞页面）。 */
  async function loadDefaults(): Promise<void> {
    try {
      const settings = await get<Record<string, string>>('/settings')
      const providerId = settings['ai.defaultProviderId']
      const modelKey = settings['ai.defaultModelKey']
      defaultProviderId.value = providerId && providerId !== '' ? Number(providerId) : null
      defaultModelKey.value = modelKey && modelKey !== '' ? modelKey : null
    } catch {
      // 设置不可用：沿用内置默认（null），由 resolvedDefault 退回第一个可用模型
      defaultProviderId.value = null
      defaultModelKey.value = null
    }
  }

  /** 某供应商下的启用模型。 */
  function modelsOf(providerId: number): AggregatedModel[] {
    return models.value.filter((model) => model.providerId === providerId && model.enabled)
  }

  function setProviders(next: ProviderSummary[]): void {
    providers.value = next
  }

  function setModels(next: AggregatedModel[]): void {
    models.value = next
  }

  return {
    providers,
    models,
    groupedModels,
    hasAvailableModel,
    resolvedDefault,
    defaultIsConfigured,
    defaultProviderId,
    defaultModelKey,
    loading,
    error,
    load,
    loadDefaults,
    modelsOf,
    setProviders,
    setModels,
  }
})

/**
 * 供应商/模型管理动作（TASK-049）。
 *
 * 复用 `provider-api` 的类型化封装；所有写操作后刷新列表，
 * 保证界面与后端一致（不做乐观更新，避免"看起来成功"）。
 */
export function useProviderAdmin() {
  const store = useProviderStore()
  const busy = ref(false)
  const lastError = ref<ApiError | null>(null)

  async function reload(): Promise<void> {
    await store.load()
  }

  async function run<T>(action: () => Promise<T>): Promise<T | null> {
    busy.value = true
    lastError.value = null
    try {
      const result = await action()
      await reload()
      return result
    } catch (error) {
      lastError.value =
        error instanceof ApiError ? error : new ApiError('COMMON_NETWORK_ERROR', '操作失败')
      return null
    } finally {
      busy.value = false
    }
  }

  return {
    store,
    busy,
    lastError,
    reload,
    run,
    createProvider: (input: ProviderCreateInput) => run(() => createProvider(input)),
    updateProvider: (id: number, input: ProviderUpdateInput) =>
      run(() => updateProvider(id, input)),
    deleteProvider: (id: number) => run(() => deleteProvider(id)),
    testProvider: (id: number) => run(() => testProvider(id)),
    createModel: (providerId: number, input: ModelInput) =>
      run(() => createModel(providerId, input)),
    updateModel: (id: number, input: Partial<ModelInput>) => run(() => updateModel(id, input)),
    deleteModel: (id: number) => run(() => deleteModel(id)),
    syncModels: (providerId: number) => run(() => syncModels(providerId)),
    listProviderModels,
  }
}