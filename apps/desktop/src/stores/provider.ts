import { defineStore } from 'pinia'
import { computed, ref } from 'vue'
import { get } from '../services/http'

/** 供应商与模型（TASK-010 骨架；TASK-017/018 端点就绪后于 TASK-030 接入真实数据）。 */
export interface ProviderSummary {
  id: number
  code: string
  name: string
  protocol: string
  baseUrl: string
  enabled: boolean
  hasCredential: boolean
  keyHint?: string
}

export interface ModelSummary {
  id: number
  providerId: number
  modelKey: string
  displayName: string
  enabled: boolean
  isDefault: boolean
}

export const useProviderStore = defineStore('provider', () => {
  const providers = ref<ProviderSummary[]>([])
  const models = ref<ModelSummary[]>([])
  const loading = ref(false)
  const error = ref<string | null>(null)

  /** 可用模型：供应商启用 + 模型启用（问答选择器只列这些）。 */
  const enabledModels = computed(() => {
    const enabledProviderIds = new Set(
      providers.value.filter((provider) => provider.enabled).map((provider) => provider.id),
    )
    return models.value.filter(
      (model) => model.enabled && enabledProviderIds.has(model.providerId),
    )
  })

  /** GET /providers + GET /models（并行，任一失败整体失败并记录错误）。 */
  async function load(): Promise<void> {
    loading.value = true
    error.value = null
    try {
      const [providerData, modelData] = await Promise.all([
        get<{ items: ProviderSummary[] }>('/providers'),
        get<{ items: ModelSummary[] }>('/models'),
      ])
      providers.value = providerData.items ?? []
      models.value = modelData.items ?? []
    } catch (e) {
      error.value = e instanceof Error ? e.message : String(e)
      throw e
    } finally {
      loading.value = false
    }
  }

  /** 某供应商下的启用模型。 */
  function modelsOf(providerId: number): ModelSummary[] {
    return models.value.filter((model) => model.providerId === providerId && model.enabled)
  }

  function setProviders(next: ProviderSummary[]): void {
    providers.value = next
  }

  function setModels(next: ModelSummary[]): void {
    models.value = next
  }

  return {
    providers,
    models,
    enabledModels,
    loading,
    error,
    load,
    modelsOf,
    setProviders,
    setModels,
  }
})
