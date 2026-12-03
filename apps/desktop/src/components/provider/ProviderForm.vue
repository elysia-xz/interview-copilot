<script setup lang="ts">
import type { FieldError, ProviderDto, ProviderProtocol } from '../../services/provider-api'
import { keyMaskLabel, validateProviderForm } from '../../services/provider-api'

/**
 * 供应商表单（TASK-049）。
 *
 * 安全要点：`apiKey` 为 `type=password` 且 **不回填**；编辑时只展示掩码提示，
 * 留空表示"不更换凭据"（与 API.md 约定一致）。
 */
const props = defineProps<{
  /** 编辑对象；null 表示新增。 */
  provider: ProviderDto | null
  busy?: boolean
}>()

const emit = defineEmits<{
  submit: [
    payload: {
      code: string
      name: string
      protocol: ProviderProtocol
      baseUrl: string
      apiKey?: string
      enabled: boolean
    },
  ]
  cancel: []
}>()

const isEdit = computed(() => props.provider != null)

const form = ref({
  code: '',
  name: '',
  protocol: 'OPENAI_COMPATIBLE' as ProviderProtocol,
  baseUrl: '',
  apiKey: '',
  enabled: true,
})

const errors = ref<FieldError[]>([])

watch(
  () => props.provider,
  (provider) => {
    errors.value = []
    form.value = {
      code: provider?.code ?? '',
      name: provider?.name ?? '',
      protocol: (provider?.protocol ?? 'OPENAI_COMPATIBLE') as ProviderProtocol,
      baseUrl: provider?.baseUrl ?? '',
      // 永不回填明文
      apiKey: '',
      enabled: provider?.enabled ?? true,
    }
  },
  { immediate: true },
)

const credentialHint = computed(() =>
  props.provider ? keyMaskLabel(props.provider) : '尚未配置 Key',
)

function errorOf(field: string): string | undefined {
  return errors.value.find((item) => item.field === field)?.message
}

function onSubmit(): void {
  const validation = validateProviderForm({
    code: form.value.code,
    name: form.value.name,
    protocol: form.value.protocol,
    baseUrl: form.value.baseUrl,
    requireCode: !isEdit.value,
  })
  errors.value = validation
  if (validation.length > 0) {
    return
  }
  emit('submit', {
    code: form.value.code.trim(),
    name: form.value.name.trim(),
    protocol: form.value.protocol,
    baseUrl: form.value.baseUrl.trim(),
    // 留空则不传，避免覆盖已有凭据
    ...(form.value.apiKey ? { apiKey: form.value.apiKey } : {}),
    enabled: form.value.enabled,
  })
}
</script>

<template>
  <section class="provider-form">
    <h3>{{ isEdit ? '编辑供应商' : '新增供应商' }}</h3>

    <div class="provider-form__row">
      <label class="provider-form__label">标识（code）</label>
      <el-input
        v-model="form.code"
        :disabled="isEdit"
        placeholder="小写字母、数字与连字符，如 my-openai"
      />
      <p v-if="errorOf('code')" class="provider-form__error">{{ errorOf('code') }}</p>
      <p v-else class="provider-form__hint">创建后不可修改，用于内部唯一标识。</p>
    </div>

    <div class="provider-form__row">
      <label class="provider-form__label">名称</label>
      <el-input v-model="form.name" placeholder="展示名称" />
      <p v-if="errorOf('name')" class="provider-form__error">{{ errorOf('name') }}</p>
    </div>

    <div class="provider-form__row">
      <label class="provider-form__label">协议</label>
      <el-select v-model="form.protocol" class="provider-form__control">
        <el-option label="OpenAI 兼容" value="OPENAI_COMPATIBLE" />
        <el-option label="Anthropic" value="ANTHROPIC" />
        <el-option label="Gemini" value="GEMINI" />
      </el-select>
      <p v-if="errorOf('protocol')" class="provider-form__error">{{ errorOf('protocol') }}</p>
    </div>

    <div class="provider-form__row">
      <label class="provider-form__label">Base URL</label>
      <el-input v-model="form.baseUrl" placeholder="https://api.example.com/v1" />
      <p v-if="errorOf('baseUrl')" class="provider-form__error">{{ errorOf('baseUrl') }}</p>
    </div>

    <div class="provider-form__row">
      <label class="provider-form__label">API Key</label>
      <el-input
        v-model="form.apiKey"
        type="password"
        :show-password="false"
        autocomplete="off"
        :placeholder="isEdit ? '留空表示不更换' : '粘贴 API Key'"
      />
      <p class="provider-form__hint">
        当前：{{ credentialHint }}。Key 保存到 Windows 凭据管理器（不可用时降级为 DPAPI 加密文件），
        界面与数据库都不保存明文。
      </p>
    </div>

    <div class="provider-form__row provider-form__row--inline">
      <label class="provider-form__label">启用</label>
      <el-switch v-model="form.enabled" />
    </div>

    <div class="provider-form__actions">
      <el-button size="small" @click="emit('cancel')">取消</el-button>
      <el-button size="small" type="primary" :loading="props.busy" @click="onSubmit">
        保存
      </el-button>
    </div>
  </section>
</template>

<style scoped>
.provider-form {
  display: flex;
  flex-direction: column;
  gap: 10px;
  padding: 4px 0;
}

.provider-form h3 {
  margin: 0;
  font-size: 14px;
}

.provider-form__row {
  display: flex;
  flex-direction: column;
  gap: 4px;
}

.provider-form__row--inline {
  flex-direction: row;
  align-items: center;
  gap: 10px;
}

.provider-form__label {
  font-size: 12px;
  color: var(--icp-text-muted);
}

.provider-form__control {
  width: 220px;
}

.provider-form__hint {
  margin: 0;
  font-size: 11px;
  color: var(--icp-text-muted);
  line-height: 1.5;
}

.provider-form__error {
  margin: 0;
  font-size: 11px;
  color: var(--el-color-danger);
}

.provider-form__actions {
  display: flex;
  gap: 8px;
  margin-top: 4px;
}
</style>
