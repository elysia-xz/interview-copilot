import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { createPinia, setActivePinia } from 'pinia'
import { resetEndpointCache, setEndpointProvider } from '../src/services/http'
import { useProviderStore, type AggregatedModel } from '../src/stores/provider'

const ENDPOINT = { baseUrl: 'http://127.0.0.1:18765/api/v1', token: 't' }

function jsonResponse(body: unknown): Response {
  return new Response(JSON.stringify(body), {
    status: 200,
    headers: { 'Content-Type': 'application/json' },
  })
}

function model(overrides: Partial<AggregatedModel> & { providerId: number; modelKey: string }): AggregatedModel {
  return {
    id: Math.floor(Math.random() * 10000),
    providerCode: `p${overrides.providerId}`,
    providerName: `供应商 ${overrides.providerId}`,
    protocol: 'OPENAI_COMPATIBLE',
    displayName: overrides.modelKey,
    enabled: true,
    isDefault: false,
    ...overrides,
  }
}

describe('UT-MODEL-001 分组与可用性', () => {
  beforeEach(() => {
    setActivePinia(createPinia())
    setEndpointProvider(async () => ENDPOINT)
  })

  afterEach(() => {
    vi.restoreAllMocks()
    resetEndpointCache()
  })

  it('按供应商分组，只保留启用模型', async () => {
    vi.stubGlobal(
      'fetch',
      vi.fn(async (url: string) => {
        if (String(url).includes('/models')) {
          return jsonResponse({
            success: true,
            data: {
              items: [
                model({ providerId: 1, modelKey: 'a' }),
                model({ providerId: 1, modelKey: 'b' }),
                model({ providerId: 2, modelKey: 'c' }),
                model({ providerId: 2, modelKey: 'd', enabled: false }),
              ],
            },
          })
        }
        return jsonResponse({ success: true, data: { items: [] } })
      }),
    )

    const store = useProviderStore()
    await store.load()

    expect(store.groupedModels).toHaveLength(2)
    const first = store.groupedModels.find((group) => group.providerId === 1)
    expect(first?.models.map((m) => m.modelKey)).toEqual(['a', 'b'])
    const second = store.groupedModels.find((group) => group.providerId === 2)
    expect(second?.models.map((m) => m.modelKey)).toEqual(['c'])
  })

  it('请求携带 enabledOnly=true', async () => {
    const fetchMock = vi.fn(async () => jsonResponse({ success: true, data: { items: [] } }))
    vi.stubGlobal('fetch', fetchMock)

    await useProviderStore().load()

    const urls = fetchMock.mock.calls.map((call) => String(call[0]))
    expect(urls.some((url) => url.includes('/models?enabledOnly=true'))).toBe(true)
  })

  it('无模型时 hasAvailableModel=false', async () => {
    vi.stubGlobal('fetch', vi.fn(async () => jsonResponse({ success: true, data: { items: [] } })))

    const store = useProviderStore()
    await store.load()

    expect(store.hasAvailableModel).toBe(false)
    expect(store.resolvedDefault).toBeNull()
  })
})

describe('UT-MODEL-002 默认模型解析', () => {
  beforeEach(() => {
    setActivePinia(createPinia())
    setEndpointProvider(async () => ENDPOINT)
  })

  afterEach(() => {
    vi.restoreAllMocks()
    resetEndpointCache()
  })

  function stubWithSettings(settings: Record<string, string>, items: AggregatedModel[]): void {
    vi.stubGlobal(
      'fetch',
      vi.fn(async (url: string) => {
        if (String(url).includes('/settings')) {
          return jsonResponse({ success: true, data: settings })
        }
        if (String(url).includes('/models')) {
          return jsonResponse({ success: true, data: { items } })
        }
        return jsonResponse({ success: true, data: { items: [] } })
      }),
    )
  }

  it('设置项指向可用模型时优先使用它', async () => {
    stubWithSettings(
      { 'ai.defaultProviderId': '2', 'ai.defaultModelKey': 'c' },
      [model({ providerId: 1, modelKey: 'a', isDefault: true }), model({ providerId: 2, modelKey: 'c' })],
    )

    const store = useProviderStore()
    await store.load({ withDefaults: true })

    expect(store.resolvedDefault).toMatchObject({ providerId: 2, modelKey: 'c' })
    expect(store.defaultIsConfigured).toBe(true)
  })

  it('设置项为空时退回模型自带默认', async () => {
    stubWithSettings(
      { 'ai.defaultProviderId': '', 'ai.defaultModelKey': '' },
      [model({ providerId: 1, modelKey: 'a' }), model({ providerId: 1, modelKey: 'b', isDefault: true })],
    )

    const store = useProviderStore()
    await store.load({ withDefaults: true })

    expect(store.resolvedDefault).toMatchObject({ providerId: 1, modelKey: 'b' })
    expect(store.defaultIsConfigured).toBe(false)
  })

  it('设置项指向已禁用/不存在模型时退回第一个可用模型', async () => {
    stubWithSettings(
      { 'ai.defaultProviderId': '9', 'ai.defaultModelKey': 'gone' },
      [model({ providerId: 1, modelKey: 'a' })],
    )

    const store = useProviderStore()
    await store.load({ withDefaults: true })

    expect(store.resolvedDefault).toMatchObject({ providerId: 1, modelKey: 'a' })
    expect(store.defaultIsConfigured).toBe(false)
  })

  it('设置接口失败不影响模型列表', async () => {
    vi.stubGlobal(
      'fetch',
      vi.fn(async (url: string) => {
        if (String(url).includes('/settings')) {
          throw new TypeError('Failed to fetch')
        }
        return jsonResponse({
          success: true,
          data: { items: [model({ providerId: 1, modelKey: 'a' })] },
        })
      }),
    )

    const store = useProviderStore()
    await store.load({ withDefaults: true })

    expect(store.models).toHaveLength(1)
    expect(store.resolvedDefault).toMatchObject({ providerId: 1, modelKey: 'a' })
    expect(store.defaultProviderId).toBeNull()
  })

  it('modelsOf 只返回该供应商启用模型', async () => {
    vi.stubGlobal(
      'fetch',
      vi.fn(async (url: string) => {
        if (String(url).includes('/models')) {
          return jsonResponse({
            success: true,
            data: {
              items: [
                model({ providerId: 1, modelKey: 'a' }),
                model({ providerId: 1, modelKey: 'b', enabled: false }),
                model({ providerId: 2, modelKey: 'c' }),
              ],
            },
          })
        }
        return jsonResponse({ success: true, data: { items: [] } })
      }),
    )

    const store = useProviderStore()
    await store.load()

    expect(store.modelsOf(1).map((m) => m.modelKey)).toEqual(['a'])
  })
})

describe('UT-MODEL-003 加载失败保留已选模型', () => {
  beforeEach(() => {
    setActivePinia(createPinia())
    setEndpointProvider(async () => ENDPOINT)
  })

  afterEach(() => {
    vi.restoreAllMocks()
    resetEndpointCache()
  })

  it('模型接口失败时记录错误且不清空已有 models', async () => {
    const store = useProviderStore()
    store.setModels([model({ providerId: 1, modelKey: 'a' })])

    vi.stubGlobal(
      'fetch',
      vi.fn(async () => {
        throw new TypeError('Failed to fetch')
      }),
    )

    await expect(store.load()).rejects.toBeTruthy()

    expect(store.error).not.toBeNull()
    expect(store.models).toHaveLength(1)
    expect(store.models[0].modelKey).toBe('a')
  })
})
