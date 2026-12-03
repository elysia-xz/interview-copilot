<script setup lang="ts">
import { computed } from 'vue'
import { useRouter } from 'vue-router'
import type { AggregatedModel } from '../../stores/provider'
import { useProviderStore } from '../../stores/provider'

/**
 * 模型选择器（TASK-038）。
 *
 * - 按供应商分组展示**启用**模型（后端 `enabledOnly=true` 已过滤）；
 * - 默认值优先级：会话已选 > 设置默认 > 第一个可用模型（并提示"未设置默认"）；
 * - 无可用模型时提供「去配置供应商」入口。
 */
const props = defineProps<{
  /** 当前选择（会话级）。 */
  providerId: number | null
  modelKey: string | null
  /** 是否在流式回答中（禁用切换）。 */
  disabled?: boolean
}>()

const emit = defineEmits<{
  change: [selection: { providerId: number; modelKey: string }]
}>()

const router = useRouter()
const providerStore = useProviderStore()

/** el-select 的值用 `providerId::modelKey` 组合，便于跨供应商唯一。 */
const value = computed(() => {
  const providerId = props.providerId ?? providerStore.resolvedDefault?.providerId ?? null
  const modelKey = props.modelKey ?? providerStore.resolvedDefault?.modelKey ?? null
  return providerId != null && modelKey ? `${providerId}::${modelKey}` : ''
})

const options = computed(() =>
  providerStore.groupedModels.map((group) => ({
    label: group.providerName,
    options: group.models.map((model: AggregatedModel) => ({
      label: model.displayName || model.modelKey,
      value: `${model.providerId}::${model.modelKey}`,
      hint: model.modelKey,
    })),
  })),
)

const isEmpty = computed(() => !providerStore.loading && !providerStore.hasAvailableModel)

const showDefaultHint = computed(
  () => !isEmpty.value && !providerStore.defaultIsConfigured && Boolean(providerStore.resolvedDefault),
)

function onChange(next: string): void {
  const [providerIdRaw, ...rest] = next.split('::')
  const providerId = Number(providerIdRaw)
  const modelKey = rest.join('::')
  if (!Number.isInteger(providerId) || !modelKey) {
    return
  }
  emit('change', { providerId, modelKey })
}

function goProviders(): void {
  void router.push('/providers')
}

async function retry(): Promise<void> {
  try {
    await providerStore.load({ withDefaults: true })
  } catch {
    // 错误态由 store.error 展示
  }
}
</script>

<template>
  <div class="model-selector">
    <div v-if="providerStore.loading" class="model-selector__state">模型加载中…</div>

    <template v-else-if="isEmpty">
      <el-tag size="small" type="warning">无可用模型</el-tag>
      <el-button link size="small" type="primary" @click="goProviders">去配置供应商</el-button>
    </template>

    <template v-else-if="providerStore.error">
      <el-tag size="small" type="danger">{{ providerStore.error.code }}</el-tag>
      <el-button link size="small" @click="retry">重试</el-button>
    </template>

    <template v-else>
      <el-select
        :model-value="value"
        size="small"
        class="model-selector__select"
        :disabled="props.disabled"
        placeholder="选择模型"
        @update:model-value="onChange"
      >
        <el-option-group v-for="group in options" :key="group.label" :label="group.label">
          <el-option
            v-for="item in group.options"
            :key="item.value"
            :label="item.label"
            :value="item.value"
          >
            <span>{{ item.label }}</span>
            <span class="model-selector__option-hint">{{ item.hint }}</span>
          </el-option>
        </el-option-group>
      </el-select>
      <el-tag v-if="showDefaultHint" size="small" type="info" class="model-selector__hint">
        未设置默认模型
      </el-tag>
    </template>
  </div>
</template>

<style scoped>
.model-selector {
  display: flex;
  align-items: center;
  gap: 8px;
}

.model-selector__select {
  width: 220px;
}

.model-selector__state {
  font-size: 12px;
  color: var(--icp-text-muted);
}

.model-selector__option-hint {
  float: right;
  margin-left: 12px;
  font-size: 11px;
  color: var(--icp-text-muted);
}

.model-selector__hint {
  cursor: default;
}
</style>
