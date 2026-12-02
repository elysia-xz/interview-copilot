import { defineStore } from 'pinia'
import { ref } from 'vue'

/** 供应商与模型（TASK-010 骨架；TASK-017/018 接入 API）。 */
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

  /** 预留给 TASK-017：GET /providers + GET /models。 */
  async function load(): Promise<void> {
    loading.value = true
    error.value = null
    try {
      // 骨架阶段无后端端点，保持空列表
      providers.value = providers.value ?? []
    } catch (e) {
      error.value = e instanceof Error ? e.message : String(e)
    } finally {
      loading.value = false
    }
  }

  function setProviders(next: ProviderSummary[]): void {
    providers.value = next
  }

  return { providers, models, loading, error, load, setProviders }
})
