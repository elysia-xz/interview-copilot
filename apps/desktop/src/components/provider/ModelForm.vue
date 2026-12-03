<script setup lang="ts">
import type { FieldError, ModelDto } from '../../services/provider-api'
import { validateModelForm } from '../../services/provider-api'

/**
 * 模型表单（TASK-049）：新增/编辑共用。
 */
const props = defineProps<{
  /** 编辑对象；null 表示新增。 */
  model: ModelDto | null
  busy?: boolean
}>()

const emit = defineEmits<{
  submit: [
    payload: {
      modelKey: string
      displayName: string
      contextWindow: number | null
      maxOutputTokens: number | null
      supportsStream: boolean
      supportsReasoning: boolean
      defaultTemperature: number
      isDefault: boolean
      enabled: boolean
    },
  ]
  cancel: []
}>()

const isEdit = computed(() => props.model != null)
const errors = ref<FieldError[]>([])

const form = ref({
  modelKey: '',
  displayName: '',
  contextWindow: null as number | null,
  maxOutputTokens: null as number | null,
  supportsStream: true,
  supportsReasoning: false,
  defaultTemperature: 0.7,
  isDefault: false,
  enabled: true,
})

watch(
  () => props.model,
  (model) => {
    errors.value = []
    form.value = {
      modelKey: model?.modelKey ?? '',
      displayName: model?.displayName ?? '',
      contextWindow: model?.contextWindow ?? null,
      maxOutputTokens: model?.maxOutputTokens ?? null,
      supportsStream: model?.supportsStream ?? true,
      supportsReasoning: model?.supportsReasoning ?? false,
      defaultTemperature: model?.defaultTemperature ?? 0.7,
      isDefault: model?.isDefault ?? false,
      enabled: model?.enabled ?? true,
    }
  },
  { immediate: true },
)

function errorOf(field: string): string | undefined {
  return errors.value.find((item) => item.field === field)?.message
}

function onSubmit(): void {
  const validation = validateModelForm({
    modelKey: form.value.modelKey,
    displayName: form.value.displayName,
    defaultTemperature: form.value.defaultTemperature,
  })
  errors.value = validation
  if (validation.length > 0) {
    return
  }
  emit('submit', {
    modelKey: form.value.modelKey.trim(),
    displayName: form.value.displayName.trim(),
    contextWindow: form.value.contextWindow,
    maxOutputTokens: form.value.maxOutputTokens,
    supportsStream: form.value.supportsStream,
    supportsReasoning: form.value.supportsReasoning,
    defaultTemperature: form.value.defaultTemperature,
    isDefault: form.value.isDefault,
    enabled: form.value.enabled,
  })
}
</script>

<template>
  <section class="model-form">
    <h3>{{ isEdit ? '编辑模型' : '新增模型' }}</h3>

    <div class="model-form__row">
      <label class="model-form__label">模型 Key</label>
      <el-input v-model="form.modelKey" :disabled="isEdit" placeholder="如 gpt-4o-mini" />
      <p v-if="errorOf('modelKey')" class="model-form__error">{{ errorOf('modelKey') }}</p>
    </div>

    <div class="model-form__row">
      <label class="model-form__label">显示名</label>
      <el-input v-model="form.displayName" placeholder="用户可见名称" />
      <p v-if="errorOf('displayName')" class="model-form__error">{{ errorOf('displayName') }}</p>
    </div>

    <div class="model-form__grid">
      <div class="model-form__row">
        <label class="model-form__label">上下文窗口</label>
        <el-input-number v-model="form.contextWindow" :min="1" :controls="false" />
      </div>
      <div class="model-form__row">
        <label class="model-form__label">最大输出</label>
        <el-input-number v-model="form.maxOutputTokens" :min="1" :controls="false" />
      </div>
      <div class="model-form__row">
        <label class="model-form__label">默认温度</label>
        <el-input-number
          v-model="form.defaultTemperature"
          :min="0"
          :max="2"
          :step="0.1"
          :precision="2"
        />
        <p v-if="errorOf('defaultTemperature')" class="model-form__error">
          {{ errorOf('defaultTemperature') }}
        </p>
      </div>
    </div>

    <div class="model-form__switches">
      <label class="model-form__switch"><el-switch v-model="form.supportsStream" /> 支持流式</label>
      <label class="model-form__switch">
        <el-switch v-model="form.supportsReasoning" /> 支持推理
      </label>
      <label class="model-form__switch"><el-switch v-model="form.enabled" /> 启用</label>
      <label class="model-form__switch"><el-switch v-model="form.isDefault" /> 设为默认</label>
    </div>

    <div class="model-form__actions">
      <el-button size="small" @click="emit('cancel')">取消</el-button>
      <el-button size="small" type="primary" :loading="props.busy" @click="onSubmit">保存</el-button>
    </div>
  </section>
</template>

<style scoped>
.model-form {
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.model-form h3 {
  margin: 0;
  font-size: 14px;
}

.model-form__row {
  display: flex;
  flex-direction: column;
  gap: 4px;
}

.model-form__grid {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: 10px;
}

.model-form__label {
  font-size: 12px;
  color: var(--icp-text-muted);
}

.model-form__error {
  margin: 0;
  font-size: 11px;
  color: var(--el-color-danger);
}

.model-form__switches {
  display: flex;
  flex-wrap: wrap;
  gap: 12px;
}

.model-form__switch {
  display: flex;
  align-items: center;
  gap: 6px;
  font-size: 12px;
}

.model-form__actions {
  display: flex;
  gap: 8px;
}
</style>
