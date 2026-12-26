<script setup lang="ts">
/**
 * STT 语音供应商设置（AUD-02）：与 AI 供应商分开的语音转文字供应商管理。
 * Key 只进本机凭据库、只显示末 4 位；「测试」只调上游 GET /models（不上传音频、不产生转写费）。
 */
import { onMounted, reactive, ref } from 'vue'
import {
  createSttProvider,
  deleteSttProvider,
  listSttProviders,
  testSttProvider,
  updateSttProvider,
  type SttProviderSummary,
} from '../../services/stt-api'

const items = ref<SttProviderSummary[]>([])
const loading = ref(true)
const msg = ref('')
const busy = ref(false)
const editing = ref<number | null>(null)
const form = reactive({ code: '', name: '', baseUrl: '', apiKey: '', enabled: true })

function err(e: unknown, fallback: string): void {
  msg.value = e instanceof Error && e.message ? e.message : fallback
}

function reset(): void {
  editing.value = null
  Object.assign(form, { code: '', name: '', baseUrl: '', apiKey: '', enabled: true })
}

async function load(): Promise<void> {
  loading.value = true
  try {
    items.value = await listSttProviders()
  } catch (e) {
    err(e, '加载 STT 供应商失败')
  } finally {
    loading.value = false
  }
}

function edit(item: SttProviderSummary): void {
  editing.value = item.id
  Object.assign(form, {
    code: item.code,
    name: item.name,
    baseUrl: item.baseUrl,
    apiKey: '',
    enabled: item.enabled,
  })
  msg.value = ''
}

async function save(): Promise<void> {
  const apiKey = form.apiKey.trim()
  busy.value = true
  msg.value = ''
  try {
    if (editing.value == null) {
      await createSttProvider({
        code: form.code.trim(),
        name: form.name.trim(),
        baseUrl: form.baseUrl.trim(),
        protocol: 'OPENAI_STT',
        language: 'zh',
        enabled: form.enabled,
        ...(apiKey ? { apiKey } : {}),
      })
    } else {
      await updateSttProvider(editing.value, {
        name: form.name.trim(),
        baseUrl: form.baseUrl.trim(),
        enabled: form.enabled,
        ...(apiKey ? { apiKey } : {}),
      })
    }
    form.apiKey = '' // 明文 Key 只用于本次请求，保存后立即清除
    reset()
    msg.value = '已保存'
    await load()
  } catch (e) {
    err(e, '保存失败（请检查编码、名称、Base URL；远程地址须 HTTPS）')
  } finally {
    busy.value = false
  }
}

async function toggle(item: SttProviderSummary): Promise<void> {
  busy.value = true
  try {
    await updateSttProvider(item.id, { enabled: !item.enabled })
    await load()
  } catch (e) {
    err(e, '切换启用状态失败')
  } finally {
    busy.value = false
  }
}

async function runTest(item: SttProviderSummary): Promise<void> {
  busy.value = true
  msg.value = ''
  try {
    const result = await testSttProvider(item.id)
    msg.value = `${item.name}：测试通过（${result.latencyMs} ms）${result.note ?? ''}`
  } catch (e) {
    err(e, '连通性测试失败')
  } finally {
    busy.value = false
  }
}

async function remove(item: SttProviderSummary): Promise<void> {
  if (!window.confirm(`删除 STT 供应商「${item.name}」？其 STT 凭据一并删除。`)) return
  busy.value = true
  try {
    await deleteSttProvider(item.id)
    if (editing.value === item.id) reset()
    msg.value = '已删除'
    await load()
  } catch (e) {
    err(e, '删除失败')
  } finally {
    busy.value = false
  }
}

onMounted(load)
</script>

<template>
  <div class="flex flex-col gap-2 text-xs leading-5">
    <p class="m-0 opacity-70">
      Key 只保存在本机凭据库、只显示末 4 位。测试只请求 {baseUrl}/models，不上传音频、不产生转写费用。
      本地不保存音频 ≠ 供应商不保存音频；语音总开关默认关闭。
    </p>
    <p v-if="msg" class="m-0" data-testid="stt-probe">{{ msg }}</p>
    <p v-if="loading">加载中…</p>
    <p v-else-if="items.length === 0" data-testid="stt-empty">尚未配置 STT 供应商；新增后可在「模拟面试」选择语音输入。</p>
    <ul v-else class="m-0 flex list-none flex-col gap-2 p-0">
      <li v-for="item in items" :key="item.id" data-testid="stt-row" class="rounded border p-2">
        <strong>{{ item.name }}</strong> <code>{{ item.code }}</code>
        · {{ item.enabled ? '已启用' : '已停用' }} · Key：{{ item.hasCredential ? `已配置 ${item.keyHint ?? ''}` : '未配置' }}
        <div class="opacity-70">{{ item.baseUrl }}</div>
        <div class="flex gap-1">
          <button type="button" data-testid="stt-edit" :disabled="busy" @click="edit(item)">编辑</button>
          <button type="button" data-testid="stt-test" :disabled="busy" @click="runTest(item)">测试</button>
          <button type="button" data-testid="stt-toggle" :disabled="busy" @click="toggle(item)">
            {{ item.enabled ? '停用' : '启用' }}
          </button>
          <button type="button" data-testid="stt-delete" :disabled="busy" @click="remove(item)">删除</button>
        </div>
      </li>
    </ul>
    <form data-testid="stt-form" class="flex flex-col gap-1" @submit.prevent="save">
      <div class="grid grid-cols-2 gap-1">
        <label>编码<input v-model="form.code" data-testid="stt-code" :disabled="editing != null" /></label>
        <label>名称<input v-model="form.name" data-testid="stt-name" /></label>
        <label>Base URL<input v-model="form.baseUrl" data-testid="stt-base-url" placeholder="https://api.example.com/v1" /></label>
        <label>API Key<input v-model="form.apiKey" type="password" data-testid="stt-api-key" :placeholder="editing != null ? '留空表示不修改' : '可留空'" /></label>
      </div>
      <label><input v-model="form.enabled" type="checkbox" /> 启用</label>
      <div class="flex gap-1">
        <button type="submit" data-testid="stt-save" :disabled="busy">{{ editing != null ? '保存修改' : '新增 STT 供应商' }}</button>
        <button type="button" @click="reset">{{ editing != null ? '取消编辑' : '清空' }}</button>
      </div>
    </form>
  </div>
</template>

<style scoped>
input:not([type='checkbox']){padding:2px 4px;border:1px solid #ccc;border-radius:4px;font-size:12px}
button{padding:2px 6px;font-size:12px;border:1px solid #ccc;border-radius:4px;cursor:pointer}
label{display:flex;flex-direction:column;gap:2px}
button:disabled{opacity:.5;cursor:not-allowed}
</style>
