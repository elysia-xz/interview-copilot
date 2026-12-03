<script setup lang="ts">
import { computed, onMounted, ref, watch } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'

import EmptyState from '../components/common/EmptyState.vue'
import LoadingState from '../components/common/LoadingState.vue'
import ErrorNotice from '../components/common/ErrorNotice.vue'
import ProviderList from '../components/provider/ProviderList.vue'
import ProviderForm from '../components/provider/ProviderForm.vue'
import ModelList from '../components/provider/ModelList.vue'
import ModelForm from '../components/provider/ModelForm.vue'
import { present, type PresentedError } from '../composables/useErrorHandler'
import { useProviderAdmin } from '../stores/provider'
import type {
  ProviderDto,
  ModelDto,
  ProviderProbeResult,
  ProviderProtocol,
} from '../services/provider-api'

/**
 * 供应商与模型管理（TASK-049）。
 *
 * 布局：左侧供应商列表 + 右侧详情（连通性测试 / 模型同步 / 模型 CRUD）。
 * 安全：API Key 只写不读，界面仅显示 `keyHint` 掩码。
 */
const admin = useProviderAdmin()
const { store } = admin

const selectedId = ref<number | null>(null)
const models = ref<ModelDto[]>([])
const modelsLoading = ref(false)

const providerFormVisible = ref(false)
const editingProvider = ref(false)
const modelFormVisible = ref(false)
const editingModel = ref<ModelDto | null>(null)

const probe = ref<ProviderProbeResult | null>(null)
const error = ref<PresentedError | null>(null)
const syncResult = ref<{ imported: number; updated: number } | null>(null)

const selectedProvider = computed(
  () => store.providers.find((item: ProviderDto) => item.id === selectedId.value) ?? null,
)

onMounted(async () => {
  try {
    await store.load()
  } catch (caught) {
    error.value = present(caught, 'banner')
  }
  if (selectedId.value == null && store.providers.length > 0) {
    selectProvider(store.providers[0].id)
  }
})

watch(selectedId, (id) => {
  if (id != null) {
    void loadModels(id)
  } else {
    models.value = []
  }
})

async function loadModels(providerId: number): Promise<void> {
  modelsLoading.value = true
  try {
    models.value = await admin.listProviderModels(providerId)
  } catch (caught) {
    models.value = []
    error.value = present(caught, 'banner')
  } finally {
    modelsLoading.value = false
  }
}

function selectProvider(id: number): void {
  selectedId.value = id
  probe.value = null
  syncResult.value = null
  error.value = null
}

function openCreateProvider(): void {
  editingProvider.value = false
  providerFormVisible.value = true
}

function openEditProvider(): void {
  if (!selectedProvider.value) {
    return
  }
  editingProvider.value = true
  providerFormVisible.value = true
}

async function onSubmitProvider(payload: {
  code: string
  name: string
  protocol: ProviderProtocol
  baseUrl: string
  apiKey?: string
  enabled: boolean
}): Promise<void> {
  if (editingProvider.value && selectedProvider.value) {
    const updated = await admin.updateProvider(selectedProvider.value.id, payload)
    if (updated) {
      ElMessage.success('供应商已更新')
      providerFormVisible.value = false
    }
  } else {
    const created = await admin.createProvider(payload)
    if (created) {
      ElMessage.success('供应商已创建')
      providerFormVisible.value = false
      selectProvider(created.id)
    }
  }
  if (admin.lastError.value) {
    error.value = present(admin.lastError.value, 'banner')
  }
}

async function onDeleteProvider(): Promise<void> {
  const provider = selectedProvider.value
  if (!provider) {
    return
  }
  const extra = provider.isBuiltin
    ? '这是内置（种子）供应商：删除后**不会**在下次启动时自动重建。'
    : '删除后其模型与本地凭据引用会一并移除。'
  try {
    await ElMessageBox.confirm(
      `确定删除供应商「${provider.name}」吗？${extra}`,
      '删除供应商',
      { type: 'warning', confirmButtonText: '删除', cancelButtonText: '取消' },
    )
  } catch {
    return
  }

  const ok = await admin.deleteProvider(provider.id)
  if (ok !== null) {
    ElMessage.success('供应商已删除')
    selectedId.value = store.providers[0]?.id ?? null
  } else if (admin.lastError.value) {
    error.value = present(admin.lastError.value, 'banner')
  }
}

async function onTest(): Promise<void> {
  const provider = selectedProvider.value
  if (!provider) {
    return
  }
  probe.value = null
  const result = await admin.testProvider(provider.id)
  if (result) {
    probe.value = result
  } else if (admin.lastError.value) {
    error.value = present(admin.lastError.value, 'banner')
  }
}

async function onSync(): Promise<void> {
  const provider = selectedProvider.value
  if (!provider) {
    return
  }
  syncResult.value = null
  const result = await admin.syncModels(provider.id)
  if (result) {
    syncResult.value = { imported: result.imported, updated: result.updated }
    await loadModels(provider.id)
    ElMessage.success(`同步完成：新增 ${result.imported}，更新 ${result.updated}`)
  } else if (admin.lastError.value) {
    error.value = present(admin.lastError.value, 'banner')
  }
}

function openCreateModel(): void {
  editingModel.value = null
  modelFormVisible.value = true
}

function openEditModel(model: ModelDto): void {
  editingModel.value = model
  modelFormVisible.value = true
}

async function onSubmitModel(payload: {
  modelKey: string
  displayName: string
  contextWindow: number | null
  maxOutputTokens: number | null
  supportsStream: boolean
  supportsReasoning: boolean
  defaultTemperature: number
  isDefault: boolean
  enabled: boolean
}): Promise<void> {
  const providerId = selectedId.value
  if (providerId == null) {
    return
  }
  const target = editingModel.value
  const result = target
    ? await admin.updateModel(target.id, payload)
    : await admin.createModel(providerId, payload)

  if (result) {
    ElMessage.success(target ? '模型已更新' : '模型已创建')
    modelFormVisible.value = false
    await loadModels(providerId)
  } else if (admin.lastError.value) {
    error.value = present(admin.lastError.value, 'banner')
  }
}

async function onSetDefault(model: ModelDto): Promise<void> {
  const result = await admin.updateModel(model.id, { isDefault: true })
  if (result) {
    ElMessage.success('已设为默认模型')
    if (selectedId.value != null) {
      await loadModels(selectedId.value)
    }
  } else if (admin.lastError.value) {
    error.value = present(admin.lastError.value, 'banner')
  }
}

async function onDeleteModel(model: ModelDto): Promise<void> {
  try {
    await ElMessageBox.confirm(`确定删除模型「${model.displayName}」吗？`, '删除模型', {
      type: 'warning',
      confirmButtonText: '删除',
      cancelButtonText: '取消',
    })
  } catch {
    return
  }
  const ok = await admin.deleteModel(model.id)
  if (ok !== null) {
    ElMessage.success('模型已删除')
    if (selectedId.value != null) {
      await loadModels(selectedId.value)
    }
  } else if (admin.lastError.value) {
    error.value = present(admin.lastError.value, 'banner')
  }
}
</script>

<template>
  <section class="providers-page">
    <header class="page-header">
      <h2>供应商</h2>
      <span class="hint">API Key 仅保存在系统凭据管理器，界面只显示末四位</span>
    </header>

    <ErrorNotice v-if="error" :error="error" @retry="store.load()" @close="error = null" />

    <div class="providers-page__body">
      <ProviderList
        :providers="store.providers"
        :current-id="selectedId"
        :loading="store.loading"
        @select="selectProvider"
        @create="openCreateProvider"
      />

      <div class="providers-page__detail">
        <ProviderForm
          v-if="providerFormVisible"
          :provider="editingProvider ? selectedProvider : null"
          :busy="admin.busy.value"
          @submit="onSubmitProvider"
          @cancel="providerFormVisible = false"
        />

        <template v-else-if="selectedProvider">
          <div class="provider-detail__header">
            <div>
              <h3 class="provider-detail__name">{{ selectedProvider.name }}</h3>
              <p class="provider-detail__meta">
                {{ selectedProvider.protocol }} · {{ selectedProvider.baseUrl || '（默认端点）' }}
              </p>
            </div>
            <div class="provider-detail__actions">
              <el-button size="small" @click="onTest">测试连通性</el-button>
              <el-button size="small" @click="onSync">同步模型</el-button>
              <el-button size="small" @click="openEditProvider">编辑</el-button>
              <el-button size="small" type="danger" plain @click="onDeleteProvider">删除</el-button>
            </div>
          </div>

          <div v-if="probe" class="probe-result" :data-ok="probe.ok">
            <span v-if="probe.ok">
              连通正常 · 延迟 {{ probe.latencyMs }} ms · 可用模型
              {{ probe.models?.length ?? 0 }} 个
            </span>
            <span v-else>连接失败（延迟 {{ probe.latencyMs }} ms）</span>
          </div>

          <div v-if="syncResult" class="sync-result">
            同步完成：新增 {{ syncResult.imported }}，更新 {{ syncResult.updated }}
          </div>

          <ModelForm
            v-if="modelFormVisible"
            :model="editingModel"
            :busy="admin.busy.value"
            @submit="onSubmitModel"
            @cancel="modelFormVisible = false"
          />

          <ModelList
            v-else
            :models="models"
            :loading="modelsLoading"
            @create="openCreateModel"
            @edit="openEditModel"
            @remove="onDeleteModel"
            @set-default="onSetDefault"
          />
        </template>

        <LoadingState v-else-if="store.loading" label="正在加载供应商…" :rows="3" />

        <EmptyState
          v-else
          :variant="store.providers.length === 0 ? 'guide' : 'empty'"
          :title="store.providers.length === 0 ? '尚未配置供应商' : '尚未选择供应商'"
          :description="
            store.providers.length === 0
              ? '添加供应商并填入 API Key，然后同步模型即可开始提问。'
              : '从左侧选择供应商查看详情。'
          "
        >
          <el-button
            v-if="store.providers.length === 0"
            size="small"
            type="primary"
            @click="openCreateProvider"
          >
            新增供应商
          </el-button>
        </EmptyState>
      </div>
    </div>
  </section>
</template>

<style scoped>
.providers-page {
  display: flex;
  flex-direction: column;
  height: 100%;
  min-height: 0;
}

.providers-page__body {
  flex: 1;
  min-height: 0;
  display: flex;
  border-top: 1px solid var(--icp-border);
}

.providers-page__detail {
  flex: 1;
  min-width: 0;
  overflow-y: auto;
  padding: 12px 14px;
}

.provider-detail__header {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 12px;
  margin-bottom: 10px;
}

.provider-detail__name {
  margin: 0;
  font-size: 15px;
}

.provider-detail__meta {
  margin: 2px 0 0;
  font-size: 11px;
  color: var(--icp-text-muted);
}

.provider-detail__actions {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
}

.probe-result,
.sync-result {
  font-size: 12px;
  padding: 6px 10px;
  border-radius: 6px;
  margin-bottom: 8px;
  background: var(--icp-surface-raised);
}

.probe-result[data-ok='true'] {
  color: var(--el-color-success);
}

.probe-result[data-ok='false'] {
  color: var(--el-color-danger);
}
</style>
