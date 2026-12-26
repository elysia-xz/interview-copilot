import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { flushPromises, mount } from '@vue/test-utils'
import { resetEndpointCache, setEndpointProvider } from '../src/services/http'

/**
 * UT-STT-UI-001：STT 语音供应商设置界面（AUD-02）。
 * 覆盖：列表（只显示末 4 位、不回显 Key）、新增（含 apiKey 提交）、编辑（留空不改 Key）、
 * 连通性测试、启用/停用、删除（确认后调用 DELETE）。
 */
const { ElMessage } = vi.hoisted(() => ({
  ElMessage: { success: vi.fn(), error: vi.fn(), warning: vi.fn(), info: vi.fn() },
}))

vi.mock('element-plus', async () => {
  const actual = await vi.importActual<Record<string, unknown>>('element-plus')
  return {
    ...actual,
    ElMessage,
    ElMessageBox: { confirm: vi.fn(), prompt: vi.fn() },
  }
})

import { ElMessageBox } from 'element-plus'

interface Row {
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
}

function envelope(data: unknown, status = 200): Response {
  return new Response(JSON.stringify({ success: true, data }), {
    status,
    headers: { 'Content-Type': 'application/json' },
  })
}

function makeRows(): Row[] {
  return [
    {
      id: 5,
      code: 'my-stt',
      name: '我的 STT',
      protocol: 'OPENAI_STT',
      baseUrl: 'https://stt.example.com/v1',
      language: 'zh',
      hasCredential: true,
      keyHint: '9999',
      enabled: true,
      isBuiltin: false,
      sortOrder: 0,
    },
  ]
}

describe('UT-STT-UI-001 STT 语音供应商设置', () => {
  let rows: Row[] = []
  let nextId = 20
  let requests: Array<{ method: string; path: string; body: unknown }> = []

  beforeEach(() => {
    rows = makeRows()
    nextId = 20
    requests = []
    ElMessage.success.mockClear()
    ;(ElMessageBox.confirm as unknown as ReturnType<typeof vi.fn>).mockReset()
    setEndpointProvider(async () => ({ baseUrl: 'http://127.0.0.1:1/api/v1', token: 't' }))
    vi.stubGlobal(
      'fetch',
      vi.fn(async (input: RequestInfo | URL, init?: RequestInit) => {
        const url = new URL(String(input))
        const path = url.pathname
        const method = (init?.method ?? 'GET').toUpperCase()
        const body =
          init?.body && typeof init.body === 'string' ? JSON.parse(init.body) : undefined
        requests.push({ method, path, body })

        if (method === 'GET' && path.endsWith('/stt/providers')) {
          return envelope({ items: rows })
        }
        if (method === 'POST' && path.endsWith('/stt/providers')) {
          const created: Row = {
            id: nextId++,
            code: body.code,
            name: body.name,
            protocol: body.protocol ?? 'OPENAI_STT',
            baseUrl: body.baseUrl,
            language: body.language ?? null,
            hasCredential: Boolean(body.apiKey),
            keyHint: body.apiKey ? String(body.apiKey).slice(-4) : null,
            enabled: body.enabled !== false,
            isBuiltin: false,
            sortOrder: 0,
          }
          rows = [...rows, created]
          return envelope(created)
        }
        const testMatch = path.match(/\/stt\/providers\/(\d+)\/test$/)
        if (method === 'POST' && testMatch) {
          return envelope({
            ok: true,
            latencyMs: 123,
            note: '仅验证连通性/鉴权，未上传音频、未产生转写费用',
          })
        }
        const oneMatch = path.match(/\/stt\/providers\/(\d+)$/)
        if (method === 'PUT' && oneMatch) {
          const id = Number(oneMatch[1])
          rows = rows.map((row) =>
            row.id === id
              ? {
                  ...row,
                  ...body,
                  hasCredential: body.apiKey ? true : row.hasCredential,
                }
              : row,
          )
          return envelope(rows.find((row) => row.id === id))
        }
        if (method === 'DELETE' && oneMatch) {
          const id = Number(oneMatch[1])
          rows = rows.filter((row) => row.id !== id)
          return envelope({ id, deleted: true })
        }
        return envelope({ items: [] })
      }),
    )
  })

  afterEach(() => {
    vi.unstubAllGlobals()
    vi.restoreAllMocks()
    resetEndpointCache()
  })

  it('加载列表：显示名称/编码/启用状态与 Key 末 4 位，不显示明文 Key', async () => {
    const Comp = (await import('../src/components/settings/SttProviderSettings.vue')).default
    const wrapper = mount(Comp)
    await flushPromises()

    const row = wrapper.find('[data-testid="stt-row"]')
    expect(row.exists()).toBe(true)
    expect(row.text()).toContain('我的 STT')
    expect(row.text()).toContain('my-stt')
    expect(row.text()).toContain('已配置')
    expect(row.text()).toContain('9999')
    expect(wrapper.findAll('[data-testid="stt-row"]')).toHaveLength(1)
  })

  it('新增供应商：提交 code/name/baseUrl/protocol/apiKey，成功后清空明文与表单并刷新列表', async () => {
    const Comp = (await import('../src/components/settings/SttProviderSettings.vue')).default
    const wrapper = mount(Comp)
    await flushPromises()

    await wrapper.find('[data-testid="stt-code"]').setValue('new-stt')
    await wrapper.find('[data-testid="stt-name"]').setValue('新 STT')
    await wrapper.find('[data-testid="stt-base-url"]').setValue('https://stt.example.com/v1')
    await wrapper.find('[data-testid="stt-api-key"]').setValue('sk-new-key-123456')
    await wrapper.find('[data-testid="stt-form"]').trigger('submit')
    await flushPromises()

    const post = requests.find(
      (request) => request.method === 'POST' && request.path.endsWith('/stt/providers'),
    )
    expect(post).toBeTruthy()
    expect(post!.body).toMatchObject({
      code: 'new-stt',
      name: '新 STT',
      protocol: 'OPENAI_STT',
      baseUrl: 'https://stt.example.com/v1',
      language: 'zh',
      apiKey: 'sk-new-key-123456',
      enabled: true,
    })
    expect(wrapper.findAll('[data-testid="stt-row"]')).toHaveLength(2)
    expect(wrapper.text()).toContain('新 STT')
    // 保存后立即清除表单中的明文 Key
    expect((wrapper.find('[data-testid="stt-api-key"]').element as HTMLInputElement).value).toBe('')
    expect(wrapper.text()).toContain('已保存')
  })

  it('编辑：code 只读、Key 留空时不提交 apiKey（不覆盖已保存 Key）', async () => {
    const Comp = (await import('../src/components/settings/SttProviderSettings.vue')).default
    const wrapper = mount(Comp)
    await flushPromises()

    await wrapper.find('[data-testid="stt-edit"]').trigger('click')
    await flushPromises()
    expect((wrapper.find('[data-testid="stt-code"]').element as HTMLInputElement).disabled).toBe(true)
    expect((wrapper.find('[data-testid="stt-api-key"]').element as HTMLInputElement).value).toBe('')
    await wrapper.find('[data-testid="stt-name"]').setValue('改名后的 STT')
    await wrapper.find('[data-testid="stt-form"]').trigger('submit')
    await flushPromises()

    const put = requests.find((request) => request.method === 'PUT')
    expect(put).toBeTruthy()
    expect(put!.path).toContain('/stt/providers/5')
    expect(put!.body).toMatchObject({ name: '改名后的 STT', enabled: true })
    expect((put!.body as Record<string, unknown>).apiKey).toBeUndefined()
    expect(wrapper.find('[data-testid="stt-row"]').text()).toContain('改名后的 STT')
  })

  it('测试连通只调用 /test（不上传音频）；启用/停用切换；删除需确认后才调用 DELETE', async () => {
    const Comp = (await import('../src/components/settings/SttProviderSettings.vue')).default
    const wrapper = mount(Comp)
    await flushPromises()

    await wrapper.find('[data-testid="stt-test"]').trigger('click')
    await flushPromises()
    expect(
      requests.some(
        (request) => request.method === 'POST' && request.path.endsWith('/stt/providers/5/test'),
      ),
    ).toBe(true)
    const probe = wrapper.find('[data-testid="stt-probe"]').text()
    expect(probe).toContain('123 ms')
    expect(probe).toContain('未上传音频')
    // 没有任何音频上传请求
    expect(requests.some((request) => request.path.endsWith('/voice/stt'))).toBe(false)

    await wrapper.find('[data-testid="stt-toggle"]').trigger('click')
    await flushPromises()
    const toggle = requests.find((request) => request.method === 'PUT')
    expect(toggle!.body).toMatchObject({ enabled: false })
    expect(wrapper.find('[data-testid="stt-row"]').text()).toContain('已停用')

    // 取消确认 → 不删
    const confirmSpy = vi.spyOn(window, 'confirm').mockReturnValueOnce(false)
    await wrapper.find('[data-testid="stt-delete"]').trigger('click')
    await flushPromises()
    expect(requests.some((request) => request.method === 'DELETE')).toBe(false)

    confirmSpy.mockReturnValueOnce(true)
    await wrapper.find('[data-testid="stt-delete"]').trigger('click')
    await flushPromises()
    expect(requests.some((request) => request.method === 'DELETE')).toBe(true)
    expect(wrapper.find('[data-testid="stt-empty"]').exists()).toBe(true)
  })
})
