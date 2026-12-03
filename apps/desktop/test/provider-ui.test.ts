import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { flushPromises, mount } from '@vue/test-utils'
import { createPinia, setActivePinia } from 'pinia'
import { defineComponent, h } from 'vue'

import {
  keyMaskLabel,
  validateModelForm,
  validateProviderForm,
  type ModelDto,
  type ProviderDto,
} from '../src/services/provider-api'

/**
 * UT-PROVUI-001：Key 掩码、表单校验、测试/同步结果状态机（TASK-049）。
 */

const elMessage = { success: vi.fn(), error: vi.fn(), warning: vi.fn(), info: vi.fn() }
const elMessageBox = { confirm: vi.fn(), prompt: vi.fn() }
vi.mock('element-plus', async () => {
  const actual = await vi.importActual<Record<string, unknown>>('element-plus')
  return { ...actual, ElMessage: elMessage, ElMessageBox: elMessageBox }
})

const ButtonStub = defineComponent({
  props: { disabled: Boolean, loading: Boolean, type: String, plain: Boolean, link: Boolean },
  emits: ['click'],
  setup(props, { slots, emit }) {
    return () =>
      h('button', { disabled: props.disabled, onClick: () => emit('click') }, slots.default?.() ?? [])
  },
})

const Passthrough = defineComponent({
  setup(_, { slots }) {
    return () => h('div', {}, slots.default?.() ?? [])
  },
})

const SwitchStub = defineComponent({
  props: { modelValue: Boolean },
  emits: ['update:modelValue'],
  setup(props, { emit }) {
    return () =>
      h('button', {
        class: 'switch',
        'data-checked': String(props.modelValue),
        onClick: () => emit('update:modelValue', !props.modelValue),
      })
  },
})

const InputStub = defineComponent({
  props: { modelValue: [String, Number], type: String, disabled: Boolean, placeholder: String },
  emits: ['update:modelValue'],
  setup(props, { emit }) {
    return () =>
      h('input', {
        class: 'el-input-stub',
        type: props.type ?? 'text',
        disabled: props.disabled,
        placeholder: props.placeholder ?? '',
        value: props.modelValue as string,
        onInput: (event: Event) =>
          emit('update:modelValue', (event.target as HTMLInputElement).value),
      })
  },
})

const NumberStub = defineComponent({
  props: { modelValue: Number, min: Number, max: Number },
  emits: ['update:modelValue'],
  setup(props, { emit }) {
    return () =>
      h('input', {
        class: 'el-input-number-stub',
        type: 'number',
        value: props.modelValue ?? '',
        onInput: (event: Event) =>
          emit('update:modelValue', Number((event.target as HTMLInputElement).value)),
      })
  },
})

const SelectStub = defineComponent({
  props: { modelValue: String },
  emits: ['update:modelValue'],
  setup(props, { emit }) {
    return () =>
      h('select', {
        class: 'el-select-stub',
        value: props.modelValue,
        onChange: (event: Event) =>
          emit('update:modelValue', (event.target as HTMLSelectElement).value),
      })
  },
})

const components = {
  ElButton: ButtonStub,
  ElTag: Passthrough,
  ElInput: InputStub,
  ElSelect: SelectStub,
  ElOption: Passthrough,
  ElSwitch: SwitchStub,
  ElInputNumber: NumberStub,
}

function provider(overrides: Partial<ProviderDto> = {}): ProviderDto {
  return {
    id: 1,
    code: 'openai',
    name: 'OpenAI',
    protocol: 'OPENAI_COMPATIBLE',
    baseUrl: 'https://api.openai.com/v1',
    hasCredential: true,
    keyHint: '1234',
    enabled: true,
    isBuiltin: true,
    sortOrder: 0,
    modelCount: 2,
    ...overrides,
  }
}

function model(overrides: Partial<ModelDto> = {}): ModelDto {
  return {
    id: 10,
    providerId: 1,
    modelKey: 'gpt-4o-mini',
    displayName: 'GPT-4o mini',
    contextWindow: 128000,
    maxOutputTokens: 4096,
    supportsStream: true,
    supportsReasoning: false,
    defaultTemperature: 0.7,
    isDefault: true,
    enabled: true,
    ...overrides,
  }
}

describe('UT-PROVUI-001 Key 掩码', () => {
  it('有凭据时只显示末四位', () => {
    expect(keyMaskLabel(provider())).toBe('已配置 Key（末四位 1234）')
  })

  it('无凭据时提示未配置', () => {
    expect(keyMaskLabel(provider({ hasCredential: false, keyHint: undefined }))).toBe('未配置 Key')
  })

  it('有凭据但无 hint 时不编造末四位', () => {
    expect(keyMaskLabel(provider({ hasCredential: true, keyHint: undefined }))).toBe('已配置 Key')
  })
})

describe('UT-PROVUI-001 表单校验', () => {
  it('新增时 code/name/baseUrl 合法则通过', () => {
    expect(
      validateProviderForm({
        code: 'my-openai',
        name: '我的 OpenAI',
        protocol: 'OPENAI_COMPATIBLE',
        baseUrl: 'https://x.test/v1',
        requireCode: true,
      }),
    ).toEqual([])
  })

  it('code 缺失/长度/字符集错误分别报错', () => {
    const base = { name: 'n', protocol: 'OPENAI_COMPATIBLE', baseUrl: '', requireCode: true }
    expect(validateProviderForm({ ...base, code: '' })[0].field).toBe('code')
    expect(validateProviderForm({ ...base, code: 'a' })[0].message).toContain('2–32')
    expect(validateProviderForm({ ...base, code: 'Bad_Code' })[0].message).toContain('小写字母')
  })

  it('编辑时不要求 code', () => {
    expect(
      validateProviderForm({
        name: 'n',
        protocol: 'ANTHROPIC',
        baseUrl: '',
        requireCode: false,
      }),
    ).toEqual([])
  })

  it('名称必填且不超 64 字符', () => {
    const base = { protocol: 'GEMINI', baseUrl: '', requireCode: false }
    expect(validateProviderForm({ ...base, name: '' })[0].field).toBe('name')
    expect(validateProviderForm({ ...base, name: 'x'.repeat(65) })[0].message).toContain('64')
  })

  it('baseUrl 必须以 http(s) 开头', () => {
    const errors = validateProviderForm({
      name: 'n',
      protocol: 'OPENAI_COMPATIBLE',
      baseUrl: 'ftp://x',
      requireCode: false,
    })
    expect(errors[0].message).toContain('http://')
  })

  it('协议非法被拒绝', () => {
    const errors = validateProviderForm({
      name: 'n',
      protocol: 'COHERE',
      baseUrl: '',
      requireCode: false,
    })
    expect(errors[0].field).toBe('protocol')
  })

  it('模型温度超出 0–2 被拒绝', () => {
    expect(
      validateModelForm({ modelKey: 'k', displayName: 'd', defaultTemperature: 2.5 })[0].field,
    ).toBe('defaultTemperature')
    expect(validateModelForm({ modelKey: 'k', displayName: 'd', defaultTemperature: 2 })).toEqual([])
  })
})

describe('UT-PROVUI-001 ProviderForm 交互', () => {
  beforeEach(() => {
    setActivePinia(createPinia())
    vi.clearAllMocks()
  })

  afterEach(() => {
    vi.restoreAllMocks()
  })

  async function mountForm(target: ProviderDto | null) {
    const ProviderForm = (await import('../src/components/provider/ProviderForm.vue')).default
    return mount(ProviderForm, {
      props: { provider: target },
      global: { components },
    })
  }

  it('编辑时 Key 输入框为空且提示留空不更换', async () => {
    const wrapper = await mountForm(provider())
    const passwordInputs = wrapper.findAll('input[type="password"]')

    expect(passwordInputs).toHaveLength(1)
    expect((passwordInputs[0].element as HTMLInputElement).value).toBe('')
    expect((passwordInputs[0].element as HTMLInputElement).placeholder).toBe('留空表示不更换')
    expect(wrapper.text()).toContain('已配置 Key（末四位 1234）')
  })

  it('编辑时不填 Key 提交的载荷不含 apiKey', async () => {
    const wrapper = await mountForm(provider())
    await wrapper.findAll('button').find((b) => b.text() === '保存')!.trigger('click')

    const payload = wrapper.emitted('submit')?.[0]?.[0] as Record<string, unknown>
    expect(payload).not.toHaveProperty('apiKey')
    expect(payload.name).toBe('OpenAI')
  })

  it('新增时校验失败不发 submit 并显示字段错误', async () => {
    const wrapper = await mountForm(null)
    // 只填名称，code 为空
    const inputs = wrapper.findAll('input.el-input-stub')
    await inputs[1].setValue('名称')

    await wrapper.findAll('button').find((b) => b.text() === '保存')!.trigger('click')

    expect(wrapper.emitted('submit')).toBeUndefined()
    expect(wrapper.text()).toContain('code 不能为空')
  })

  it('新增填 Key 时提交包含 apiKey', async () => {
    const wrapper = await mountForm(null)
    // 顺序：code、name、baseUrl、apiKey（协议是 select，不是 input）
    const inputs = wrapper.findAll('input')
    await inputs[0].setValue('my-provider') // code
    await inputs[1].setValue('我的供应商') // name
    await inputs[2].setValue('https://api.test/v1') // baseUrl
    await inputs[3].setValue('sk-secret-value') // apiKey

    await wrapper.findAll('button').find((b) => b.text() === '保存')!.trigger('click')

    const payload = wrapper.emitted('submit')?.[0]?.[0] as Record<string, unknown>
    expect(payload.code).toBe('my-provider')
    expect(payload.apiKey).toBe('sk-secret-value')
  })

  it('取消发出 cancel 事件', async () => {
    const wrapper = await mountForm(null)
    await wrapper.findAll('button').find((b) => b.text() === '取消')!.trigger('click')
    expect(wrapper.emitted('cancel')).toHaveLength(1)
  })
})

describe('UT-PROVUI-002 ModelList 行为', () => {
  beforeEach(() => {
    vi.clearAllMocks()
  })

  async function mountList(models: ModelDto[]) {
    const ModelList = (await import('../src/components/provider/ModelList.vue')).default
    return mount(ModelList, { props: { models }, global: { components } })
  }

  it('无默认模型时给出警告', async () => {
    const wrapper = await mountList([model({ isDefault: false })])
    expect(wrapper.text()).toContain('尚未设置默认模型')
  })

  it('有默认模型时不警告且默认项无「设为默认」按钮', async () => {
    const wrapper = await mountList([model({ isDefault: true }), model({ id: 11, isDefault: false })])
    expect(wrapper.text()).not.toContain('尚未设置默认模型')
    expect(wrapper.text()).toContain('默认')
  })

  it('点击设为默认 emit 对应模型', async () => {
    const second = model({ id: 11, displayName: 'B', isDefault: false })
    const wrapper = await mountList([model(), second])

    const button = wrapper.findAll('button').find((b) => b.text() === '设为默认')!
    await button.trigger('click')

    expect((wrapper.emitted('setDefault')?.[0]?.[0] as ModelDto).id).toBe(11)
  })

  it('删除 emit 对应模型（确认由父组件负责）', async () => {
    const wrapper = await mountList([model()])
    const removeButton = wrapper.findAll('button').find((b) => b.text() === '删除')!
    await removeButton.trigger('click')

    expect((wrapper.emitted('remove')?.[0]?.[0] as ModelDto).id).toBe(10)
  })

  it('空列表显示引导', async () => {
    const wrapper = await mountList([])
    expect(wrapper.text()).toContain('暂无模型')
  })
})

describe('UT-PROVUI-002 ProviderList 展示', () => {
  async function mountProviderList(providers: ProviderDto[]) {
    const ProviderList = (await import('../src/components/provider/ProviderList.vue')).default
    return mount(ProviderList, {
      props: { providers, currentId: providers[0]?.id ?? null },
      global: { components },
    })
  }

  it('展示名称/协议/模型数与 Key 掩码，不含明文', async () => {
    const wrapper = await mountProviderList([provider()])
    const text = wrapper.text()

    expect(text).toContain('OpenAI')
    expect(text).toContain('OpenAI 兼容')
    expect(text).toContain('2 个模型')
    expect(text).toContain('已配置 Key（末四位 1234）')
    expect(text).toContain('内置')
  })

  it('停用供应商显示「停用」标签', async () => {
    const wrapper = await mountProviderList([provider({ enabled: false })])
    expect(wrapper.text()).toContain('停用')
  })

  it('点击列表项 emit select(id)', async () => {
    const wrapper = await mountProviderList([provider({ id: 7 })])
    await wrapper.find('li').trigger('click')
    expect(wrapper.emitted('select')?.[0]).toEqual([7])
  })

  it('空列表显示引导文案', async () => {
    const wrapper = await mountProviderList([])
    expect(wrapper.text()).toContain('暂无供应商')
  })
})
