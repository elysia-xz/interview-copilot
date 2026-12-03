<script setup lang="ts">
import type { ModelDto } from '../../services/provider-api'

/**
 * 模型列表（TASK-049）。
 *
 * - 默认模型唯一：设默认时由后端保证，界面只展示 `isDefault` 标记并提示；
 * - 删除需二次确认（由父组件弹确认框，这里只 emit）。
 */
const props = defineProps<{
  models: ModelDto[]
  loading?: boolean
}>()

const emit = defineEmits<{
  create: []
  edit: [model: ModelDto]
  remove: [model: ModelDto]
  setDefault: [model: ModelDto]
}>()

function hasDefault(): boolean {
  return props.models.some((model) => model.isDefault)
}
</script>

<template>
  <section class="model-list">
    <div class="model-list__header">
      <span class="model-list__title">模型（{{ props.models.length }}）</span>
      <el-button size="small" type="primary" @click="emit('create')">新增模型</el-button>
    </div>

    <p v-if="!props.loading && props.models.length > 0 && !hasDefault()" class="model-list__warn">
      尚未设置默认模型：问答页将无法自动选择模型。
    </p>

    <div v-if="props.loading" class="model-list__state">加载中…</div>
    <div v-else-if="props.models.length === 0" class="model-list__state">
      暂无模型，可「新增模型」或使用「同步模型」从供应商拉取。
    </div>

    <ul v-else class="model-list__items">
      <li v-for="model in props.models" :key="model.id" class="model-item" :data-model-id="model.id">
        <div class="model-item__row">
          <span class="model-item__name">{{ model.displayName }}</span>
          <el-tag v-if="model.isDefault" size="small" type="success">默认</el-tag>
          <el-tag v-if="!model.enabled" size="small" type="warning">停用</el-tag>
          <el-tag v-if="model.supportsReasoning" size="small" type="info">推理</el-tag>
        </div>
        <div class="model-item__meta">
          {{ model.modelKey }} · 温度 {{ model.defaultTemperature }}
          <template v-if="model.contextWindow"> · 上下文 {{ model.contextWindow }}</template>
        </div>
        <div class="model-item__actions">
          <el-button
            v-if="!model.isDefault"
            link
            size="small"
            @click="emit('setDefault', model)"
          >
            设为默认
          </el-button>
          <el-button link size="small" @click="emit('edit', model)">编辑</el-button>
          <el-button link size="small" type="danger" @click="emit('remove', model)">删除</el-button>
        </div>
      </li>
    </ul>
  </section>
</template>

<style scoped>
.model-list {
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.model-list__header {
  display: flex;
  align-items: center;
  justify-content: space-between;
}

.model-list__title {
  font-size: 13px;
  font-weight: 600;
}

.model-list__warn {
  margin: 0;
  font-size: 11px;
  color: var(--el-color-warning);
}

.model-list__state {
  font-size: 12px;
  color: var(--icp-text-muted);
}

.model-list__items {
  list-style: none;
  margin: 0;
  padding: 0;
  display: flex;
  flex-direction: column;
  gap: 6px;
}

.model-item {
  border: 1px solid var(--icp-border);
  border-radius: 6px;
  padding: 6px 10px;
}

.model-item__row {
  display: flex;
  align-items: center;
  gap: 6px;
}

.model-item__name {
  font-size: 13px;
}

.model-item__meta {
  font-size: 11px;
  color: var(--icp-text-muted);
  margin-top: 2px;
}

.model-item__actions {
  display: flex;
  gap: 4px;
  margin-top: 4px;
}
</style>
