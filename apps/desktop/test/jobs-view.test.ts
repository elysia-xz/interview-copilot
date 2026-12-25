import { afterEach, describe, expect, it, vi } from 'vitest'
import { flushPromises, mount } from '@vue/test-utils'
import { defineComponent, h, nextTick } from 'vue'
import { resetEndpointCache, setEndpointProvider } from '../src/services/http'
import type { JobDetail, JobRequirement, JobSummary } from '../src/services/job-api'

/**
 * UT-JOB-007：岗位 JD 管理界面（TASK-072）。
 *
 * 用内存假后端驱动页面：粘贴/上传 JD → 保存 → 解析 → 把「加分」改成「必备」→ 保存生效。
 * 覆盖 acceptance 中“用户可纠正 AI 误判”的界面链路；真实 Electron E2E 见 `e2e/specs/jobs.spec.ts`。
 */

const message = { success: vi.fn(), warning: vi.fn(), error: vi.fn(), info: vi.fn() }
const messageBox = { confirm: vi.fn(), prompt: vi.fn() }

vi.mock('element-plus', () => ({
  ElMessage: message,
  ElMessageBox: messageBox,
}))

const ElButtonStub = defineComponent({
  props: {
    disabled: Boolean,
    loading: Boolean,
    size: String,
    type: String,
    text: Boolean,
  },
  emits: ['click'],
  setup(props, { slots, emit }) {
    return () =>
      h(
        'button',
        {
          disabled: props.disabled || props.loading,
          onClick: () => emit('click'),
        },
        slots.default ? slots.default() : [],
      )
  },
})

const ElTagStub = defineComponent({
  props: { size: String, type: String },
  setup(_props, { slots }) {
    return () => h('span', { class: 'tag' }, slots.default ? slots.default() : [])
  },
})

const ElInputStub = defineComponent({
  props: {
    modelValue: { type: [String, Number], default: '' },
    type: { type: String, default: 'text' },
    placeholder: String,
    rows: Number,
  },
  emits: ['update:modelValue'],
  setup(props, { emit }) {
    return () => {
      if (props.type === 'textarea') {
        return h('textarea', {
          value: props.modelValue ?? '',
          placeholder: props.placeholder,
          onInput: (event: Event) =>
            emit('update:modelValue', (event.target as HTMLTextAreaElement).value),
        })
      }
      return h('input', {
        value: props.modelValue ?? '',
        placeholder: props.placeholder,
        onInput: (event: Event) =>
          emit('update:modelValue', (event.target as HTMLInputElement).value),
      })
    }
  },
})

const ElInputNumberStub = defineComponent({
  props: { modelValue: { type: [Number, String], default: null } },
  emits: ['update:modelValue'],
  setup(props, { emit }) {
    return () =>
      h('input', {
        type: 'number',
        value: props.modelValue ?? '',
        onInput: (event: Event) => {
          const raw = (event.target as HTMLInputElement).value
          emit('update:modelValue', raw === '' ? null : Number(raw))
        },
      })
  },
})

const stubs = {
  ElButton: ElButtonStub,
  ElInput: ElInputStub,
  ElTag: ElTagStub,
  ElInputNumber: ElInputNumberStub,
}

interface Call {
  method: string
  path: string
  body: unknown
}

interface FakeBackend {
  jobs: JobDetail[]
  calls: Call[]
  nextJobId: number
  nextRequirementId: number
  parseResult: { requirements: JobRequirement[]; seniority?: string | null; yearsRequired?: number | null; domain?: string | null }
  importResult: JobDetail | null
}

function makeJob(
  job: Partial<JobSummary>,
  requirements: Array<Partial<JobRequirement>> = [],
): JobDetail {
  const id = job.id ?? 1
  return {
    job: {
      id,
      title: '岗位',
      company: null,
      rawText: '岗位要求：精通 Java',
      seniority: null,
      yearsRequired: null,
      domain: null,
      active: false,
      parseStatus: 'PENDING',
      createdAt: '2026-12-18T00:00:00.000Z',
      updatedAt: '2026-12-18T00:00:00.000Z',
      requirementCount: requirements.length,
      ...job,
    },
    requirements: requirements.map((requirement, index) => ({
      id: requirement.id ?? index + 1,
      jobId: id,
      category: 'MUST',
      skill: 'Java',
      level: null,
      evidenceHint: null,
      confirmStatus: 'PENDING',
      sortOrder: index,
      ...requirement,
    })),
  }
}

function clone<T>(value: T): T {
  return JSON.parse(JSON.stringify(value)) as T
}

function ok(data: unknown): Response {
  return new Response(JSON.stringify({ success: true, data }), {
    status: 200,
    headers: { 'Content-Type': 'application/json' },
  })
}

function errorResponse(status: number, code: string, msg: string): Response {
  return new Response(
    JSON.stringify({ success: false, error: { code, message: msg }, traceId: 't' }),
    { status, headers: { 'Content-Type': 'application/json' } },
  )
}

function findJob(backend: FakeBackend, id: number): JobDetail | undefined {
  return backend.jobs.find((item) => item.job.id === id)
}

async function route(
  backend: FakeBackend,
  method: string,
  path: string,
  body: unknown,
): Promise<Response> {
  const input = (body && typeof body === 'object' ? body : {}) as Record<string, unknown>

  if (method === 'GET' && path === '/jobs') {
    return ok({
      items: backend.jobs.map((detail) => ({
        ...detail.job,
        requirementCount: detail.requirements.length,
      })),
    })
  }

  const detailMatch = /^\/jobs\/(\d+)$/.exec(path)
  if (method === 'GET' && detailMatch) {
    const detail = findJob(backend, Number(detailMatch[1]))
    return detail ? ok(clone(detail)) : errorResponse(404, 'JOB_NOT_FOUND', '岗位不存在')
  }
  if (method === 'DELETE' && detailMatch) {
    backend.jobs = backend.jobs.filter((item) => item.job.id !== Number(detailMatch[1]))
    return ok({ id: Number(detailMatch[1]), deleted: true })
  }
  if (method === 'PUT' && detailMatch) {
    const detail = findJob(backend, Number(detailMatch[1]))
    if (!detail) return errorResponse(404, 'JOB_NOT_FOUND', '岗位不存在')
    for (const key of ['title', 'company', 'rawText', 'seniority', 'yearsRequired', 'domain'] as const) {
      if (key in input) {
        ;(detail.job as Record<string, unknown>)[key] = input[key]
      }
    }
    return ok(clone(detail))
  }

  const parseMatch = /^\/jobs\/(\d+)\/parse$/.exec(path)
  if (method === 'POST' && parseMatch) {
    const detail = findJob(backend, Number(parseMatch[1]))
    if (!detail) return errorResponse(404, 'JOB_NOT_FOUND', '岗位不存在')
    detail.job.parseStatus = 'PARSED'
    if (backend.parseResult.seniority !== undefined) {
      detail.job.seniority = backend.parseResult.seniority
    }
    if (backend.parseResult.yearsRequired !== undefined) {
      detail.job.yearsRequired = backend.parseResult.yearsRequired
    }
    if (backend.parseResult.domain !== undefined) {
      detail.job.domain = backend.parseResult.domain
    }
    detail.requirements = backend.parseResult.requirements.map((requirement) => ({
      ...requirement,
      id: requirement.id ?? backend.nextRequirementId++,
      jobId: detail.job.id,
      confirmStatus: requirement.confirmStatus ?? 'PENDING',
    }))
    detail.job.requirementCount = detail.requirements.length
    return ok(clone(detail))
  }

  const activateMatch = /^\/jobs\/(\d+)\/activate$/.exec(path)
  if (method === 'POST' && activateMatch) {
    const targetId = Number(activateMatch[1])
    for (const detail of backend.jobs) {
      detail.job.active = detail.job.id === targetId
    }
    const detail = findJob(backend, targetId)
    return detail ? ok(clone(detail)) : errorResponse(404, 'JOB_NOT_FOUND', '岗位不存在')
  }

  if (method === 'POST' && path === '/jobs/import') {
    if (!backend.importResult) {
      return errorResponse(422, 'PROFILE_PARSE_FAILED', '文件解析失败')
    }
    const imported = clone(backend.importResult)
    imported.job.id = backend.nextJobId++
    imported.job.active = backend.jobs.length === 0
    imported.job.parseStatus = 'PENDING'
    backend.jobs.push(clone(imported))
    return ok(imported)
  }

  if (method === 'POST' && path === '/jobs') {
    const id = backend.nextJobId++
    const detail: JobDetail = makeJob(
      {
        id,
        title: String(input.title ?? ''),
        company: input.company == null ? null : String(input.company),
        rawText: input.rawText == null ? '' : String(input.rawText),
        active: backend.jobs.length === 0,
        parseStatus: 'PENDING',
      },
      [],
    )
    backend.jobs.push(clone(detail))
    return ok(clone(detail))
  }

  const addReqMatch = /^\/jobs\/(\d+)\/requirements$/.exec(path)
  if (method === 'POST' && addReqMatch) {
    const detail = findJob(backend, Number(addReqMatch[1]))
    if (!detail) return errorResponse(404, 'JOB_NOT_FOUND', '岗位不存在')
    const created: JobRequirement = {
      id: backend.nextRequirementId++,
      jobId: detail.job.id,
      category: String(input.category ?? 'MUST'),
      skill: String(input.skill ?? ''),
      level: input.level == null ? null : String(input.level),
      evidenceHint: null,
      confirmStatus: 'PENDING',
      sortOrder: detail.requirements.length,
    }
    detail.requirements.push(created)
    detail.job.requirementCount = detail.requirements.length
    return ok(clone(created))
  }

  const reqMatch = /^\/jobs\/requirements\/(\d+)$/.exec(path)
  if (reqMatch) {
    const requirementId = Number(reqMatch[1])
    let found: JobRequirement | undefined
    for (const detail of backend.jobs) {
      found = detail.requirements.find((item) => item.id === requirementId)
      if (found) break
    }
    if (!found) return errorResponse(404, 'COMMON_NOT_FOUND', '该要求不存在或已被删除')
    if (method === 'PUT') {
      if (input.category != null) found.category = String(input.category)
      if (input.skill != null) found.skill = String(input.skill)
      if (input.level !== undefined) found.level = input.level == null ? null : String(input.level)
      if (input.evidenceHint !== undefined) {
        found.evidenceHint = input.evidenceHint == null ? null : String(input.evidenceHint)
      }
      return ok(clone(found))
    }
    if (method === 'DELETE') {
      for (const detail of backend.jobs) {
        detail.requirements = detail.requirements.filter((item) => item.id !== requirementId)
        detail.job.requirementCount = detail.requirements.length
      }
      return ok({ id: requirementId, deleted: true })
    }
  }

  const confirmMatch = /^\/jobs\/requirements\/(\d+)\/confirm$/.exec(path)
  if (method === 'PATCH' && confirmMatch) {
    const requirementId = Number(confirmMatch[1])
    let found: JobRequirement | undefined
    for (const detail of backend.jobs) {
      found = detail.requirements.find((item) => item.id === requirementId)
      if (found) break
    }
    if (!found) return errorResponse(404, 'COMMON_NOT_FOUND', '该要求不存在或已被删除')
    found.confirmStatus = String(input.status ?? '')
    return ok(clone(found))
  }

  return errorResponse(404, 'COMMON_NOT_FOUND', `未匹配的测试路由：${method} ${path}`)
}

function installBackend(backend: FakeBackend): void {
  vi.stubGlobal(
    'fetch',
    vi.fn(async (url: string, init?: RequestInit) => {
      const path = new URL(url).pathname.replace(/^\/api\/v1/, '')
      const method = (init?.method ?? 'GET').toUpperCase()
      let body: unknown
      if (typeof init?.body === 'string') {
        body = JSON.parse(init.body)
      }
      backend.calls.push({ method, path, body: body ?? init?.body ?? null })
      return route(backend, method, path, body)
    }),
  )
}

async function mountJobs() {
  const JobsView = (await import('../src/views/JobsView.vue')).default
  return mount(JobsView, { global: { stubs } })
}

function findCard(wrapper: Awaited<ReturnType<typeof mountJobs>>, skill: string) {
  return wrapper.findAll('.requirement-card').find((card) => {
    const input = card.find('input[placeholder="要求内容"]')
    return input.exists() && (input.element as HTMLInputElement).value === skill
  })
}

function skillsIn(wrapper: Awaited<ReturnType<typeof mountJobs>>, columnSelector: string): string[] {
  const column = wrapper.find(columnSelector)
  if (!column.exists()) return []
  return column.findAll('.requirement-card').map((card) => {
    const input = card.find('input[placeholder="要求内容"]')
    return input.exists() ? (input.element as HTMLInputElement).value : ''
  })
}

describe('UT-JOB-007 岗位 JD 管理界面（TASK-072）', () => {
  afterEach(() => {
    resetEndpointCache()
    vi.unstubAllGlobals()
    vi.restoreAllMocks()
    message.success.mockClear()
    message.warning.mockClear()
    message.error.mockClear()
  })

  function prepare(initial: JobDetail[] = []): FakeBackend {
    setEndpointProvider(async () => ({ baseUrl: 'http://127.0.0.1:1/api/v1', token: 't' }))
    const backend: FakeBackend = {
      jobs: clone(initial),
      calls: [],
      nextJobId: Math.max(0, ...initial.map((item) => item.job.id)) + 1,
      nextRequirementId: 100,
      parseResult: { requirements: [] },
      importResult: null,
    }
    installBackend(backend)
    return backend
  }

  it('renders MUST and NICE columns with parsed requirements', async () => {
    prepare([
      makeJob(
        {
          id: 1,
          title: 'Java 后端',
          parseStatus: 'PARSED',
          active: true,
          rawText: '岗位要求：Java、Kafka',
        },
        [
          { id: 11, category: 'MUST', skill: 'Java', evidenceHint: '精通 Java' },
          { id: 12, category: 'NICE', skill: 'Kafka', evidenceHint: '熟悉 Kafka 优先' },
        ],
      ),
    ])
    const wrapper = await mountJobs()
    await flushPromises()

    expect(skillsIn(wrapper, '.req-column--must')).toEqual(['Java'])
    expect(skillsIn(wrapper, '.req-column--nice')).toEqual(['Kafka'])
    expect(wrapper.find('.req-column--nice').text()).not.toContain('Java')
    expect(wrapper.text()).toContain('待确认')
    wrapper.unmount()
  })

  it('moves a NICE requirement to MUST and persists it through PUT', async () => {
    const backend = prepare([
      makeJob(
        { id: 1, title: 'Java 后端', parseStatus: 'PARSED', active: true, rawText: 'JD' },
        [
          { id: 11, category: 'MUST', skill: 'Java' },
          { id: 12, category: 'NICE', skill: 'Kafka' },
        ],
      ),
    ])
    const wrapper = await mountJobs()
    await flushPromises()

    const niceCard = findCard(wrapper, 'Kafka')
    expect(niceCard).toBeTruthy()
    await niceCard!.find('select.requirement-card__category').setValue('MUST')
    await nextTick()

    // 未保存前：卡片立即移到必备列（便于用户复核），数据库尚未改变
    expect(skillsIn(wrapper, '.req-column--must')).toContain('Kafka')
    expect(backend.calls.some((call) => call.method === 'PUT')).toBe(false)

    const movedCard = findCard(wrapper, 'Kafka')
    expect(movedCard).toBeTruthy()
    const saveButton = movedCard!.findAll('button').find((button) => button.text().includes('保存'))
    expect(saveButton).toBeTruthy()
    await saveButton!.trigger('click')
    await flushPromises()

    const put = backend.calls.find((call) => call.method === 'PUT')
    expect(put?.path).toBe('/jobs/requirements/12')
    expect((put?.body as { category: string }).category).toBe('MUST')
    const stored = backend.jobs[0].requirements.find((item) => item.id === 12)
    expect(stored?.category).toBe('MUST')
    expect(message.success).toHaveBeenCalled()
    wrapper.unmount()
  })

  it('creates a job from pasted JD and parses it with one click', async () => {
    const backend = prepare()
    backend.parseResult = {
      seniority: 'MID',
      yearsRequired: 3,
      domain: '电商',
      requirements: [
        { id: 101, jobId: 1, category: 'MUST', skill: 'Java', level: '精通', confirmStatus: 'PENDING', sortOrder: 0 },
        { id: 102, jobId: 1, category: 'NICE', skill: 'Kafka', level: '熟悉', confirmStatus: 'PENDING', sortOrder: 1 },
      ],
    }
    const wrapper = await mountJobs()
    await flushPromises()

    await wrapper.find('input[placeholder="岗位名称"]').setValue('Java 后端')
    await wrapper.find('input[placeholder="公司（可留空）"]').setValue('某公司')
    await wrapper
      .find('textarea[placeholder^="把岗位职责"]')
      .setValue('岗位要求：精通 Java；熟悉 Kafka 优先')
    const parseButton = wrapper.findAll('button').find((button) => button.text().includes('保存并解析'))
    expect(parseButton).toBeTruthy()
    await parseButton!.trigger('click')
    await flushPromises()
    await nextTick()

    expect(backend.calls.find((call) => call.method === 'POST' && call.path === '/jobs')).toBeTruthy()
    expect(backend.calls.find((call) => call.path === '/jobs/1/parse')).toBeTruthy()
    expect(skillsIn(wrapper, '.req-column--must')).toContain('Java')
    expect(skillsIn(wrapper, '.req-column--nice')).toContain('Kafka')
    expect(wrapper.text()).toContain('已解析')
    wrapper.unmount()
  })

  it('uploads a JD file through FormData and selects the imported job', async () => {
    const backend = prepare()
    backend.importResult = makeJob(
      { id: 1, title: '导入的岗位', rawText: '岗位要求：Java', active: false },
      [],
    )
    const wrapper = await mountJobs()
    await flushPromises()

    const input = wrapper.find('input[type="file"]')
    const file = new File(['岗位要求：Java'], 'JD.txt', { type: 'text/plain' })
    Object.defineProperty(input.element, 'files', { value: [file], configurable: true })
    await input.trigger('change')
    await flushPromises()

    const importedCall = backend.calls.find((call) => call.path === '/jobs/import')
    expect(importedCall?.method).toBe('POST')
    expect(importedCall?.body).toBeInstanceOf(FormData)
    expect(wrapper.text()).toContain('导入的岗位')
    expect(wrapper.find('.job-item--active').text()).toContain('导入的岗位')
    wrapper.unmount()
  })

  it('switches between multiple jobs and confirms/rejects requirements', async () => {
    const backend = prepare([
      makeJob(
        { id: 1, title: '岗位 A', parseStatus: 'PARSED', active: true },
        [{ id: 11, category: 'MUST', skill: 'Java' }],
      ),
      makeJob(
        { id: 2, title: '岗位 B', parseStatus: 'PARSED', active: false },
        [{ id: 12, category: 'MUST', skill: 'Go' }],
      ),
    ])
    const wrapper = await mountJobs()
    await flushPromises()

    const jobB = wrapper.findAll('.job-item').find((item) => item.text().includes('岗位 B'))
    await jobB!.trigger('click')
    await flushPromises()
    expect(wrapper.find('.job-detail__head').text()).toContain('岗位 B')
    expect(skillsIn(wrapper, '.req-column--must')).toEqual(['Go'])

    const card = findCard(wrapper, 'Go')
    const confirmButton = card!.findAll('button').find((button) => button.text().trim() === '确认')
    await confirmButton!.trigger('click')
    await flushPromises()
    expect(backend.calls.find((call) => call.path === '/jobs/requirements/12/confirm')).toBeTruthy()
    expect(backend.jobs[1].requirements[0].confirmStatus).toBe('CONFIRMED')
    wrapper.unmount()
  })

  it('shows a readable banner and FAILED status when parsing fails', async () => {
    const backend = prepare([
      makeJob({ id: 1, title: 'Java 后端', rawText: 'JD', active: true }, []),
    ])
    const original = route
    // 让 parse 返回非法 JSON 错误
    vi.stubGlobal(
      'fetch',
      vi.fn(async (url: string, init?: RequestInit) => {
        const path = new URL(url).pathname.replace(/^\/api\/v1/, '')
        const method = (init?.method ?? 'GET').toUpperCase()
        if (method === 'POST' && path === '/jobs/1/parse') {
          backend.jobs[0].job.parseStatus = 'FAILED'
          return errorResponse(422, 'PROFILE_PARSE_FAILED', '模型返回内容不是合法 JSON，请重试')
        }
        if (typeof init?.body === 'string') {
          backend.calls.push({ method, path, body: JSON.parse(init.body) })
        }
        return original(backend, method, path, undefined)
      }),
    )
    const wrapper = await mountJobs()
    await flushPromises()

    const parseButton = wrapper.findAll('button').find((button) => button.text().trim() === '解析 JD')
    await parseButton!.trigger('click')
    await flushPromises()

    expect(wrapper.text()).toContain('模型返回内容不是合法 JSON')
    expect(wrapper.text()).toContain('解析失败')
    wrapper.unmount()
  })
})
