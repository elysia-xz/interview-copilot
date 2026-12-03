<script setup lang="ts">
import type { ProviderDto } from '../../services/provider-api'
import { keyMaskLabel } from '../../services/provider-api'

/**
 * 供应商列表（TASK-049）。
 *
 * 只展示**掩码后**的 Key 状态，任何位置不出现明文（`keyHint` 仅末四位）。
 */
const props = defineProps<{
  providers: ProviderDto[]
  currentId: number | null
  loading?: boolean
}>()

const emit = defineEmits<{
  select: [id: number]
  create: []
}>()

const PROTOCOL_LABELS: Record<string, string> = {
  OPENAI_COMPATIBLE: 'OpenAI 兼容',
  ANTHROPIC: 'Anthropic',
  GEMINI: 'Gemini',
}

function protocolLabel(protocol: string): string {
  return PROTOCOL_LABELS[protocol] ?? protocol
}

function maskOf(provider: ProviderDto): string {
  return keyMaskLabel(provider)
}
</script>

<template>
  <aside class="provider-list">
    <div class="provider-list__header">
      <span class="provider-list__title">供应商</span>
      <el-button size="small" type="primary" @click="emit('create')">新增</el-button>
    </div>

    <div v-if="props.loading" class="provider-list__state">加载中…</div>

    <div v-else-if="props.providers.length === 0" class="provider-list__state">
      暂无供应商，点击「新增」开始配置。
    </div>

    <ul v-else class="provider-list__items">
      <li
        v-for="provider in props.providers"
        :key="provider.id"
        class="provider-item"
        :class="{ 'provider-item--active': provider.id === props.currentId }"
        :data-provider-id="provider.id"
        @click="emit('select', provider.id)"
      >
        <div class="provider-item__row">
          <span class="provider-item__name">{{ provider.name }}</span>
          <el-tag v-if="provider.isBuiltin" size="small" type="info">内置</el-tag>
          <el-tag v-if="!provider.enabled" size="small" type="warning">停用</el-tag>
        </div>
        <div class="provider-item__meta">
          {{ protocolLabel(provider.protocol) }} · {{ provider.modelCount }} 个模型
        </div>
        <div class="provider-item__key">{{ maskOf(provider) }}</div>
      </li>
    </ul>
  </aside>
</template>

<style scoped>
.provider-list {
  width: 260px;
  flex: 0 0 auto;
  display: flex;
  flex-direction: column;
  border-right: 1px solid var(--icp-border);
  min-height: 0;
}

.provider-list__header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 8px 10px;
  border-bottom: 1px solid var(--icp-border);
}

.provider-list__title {
  font-size: 13px;
  font-weight: 600;
}

.provider-list__state {
  padding: 12px 10px;
  font-size: 12px;
  color: var(--icp-text-muted);
}

.provider-list__items {
  list-style: none;
  margin: 0;
  padding: 0;
  overflow-y: auto;
  flex: 1;
  min-height: 0;
}

.provider-item {
  padding: 8px 10px;
  border-bottom: 1px solid var(--icp-border);
  cursor: pointer;
}

.provider-item:hover {
  background: var(--icp-surface-raised);
}

.provider-item--active {
  background: var(--icp-surface-raised);
  box-shadow: inset 3px 0 0 var(--icp-primary);
}

.provider-item__row {
  display: flex;
  align-items: center;
  gap: 6px;
}

.provider-item__name {
  font-size: 13px;
  font-weight: 500;
}

.provider-item__meta,
.provider-item__key {
  font-size: 11px;
  color: var(--icp-text-muted);
  margin-top: 2px;
}
</style>
