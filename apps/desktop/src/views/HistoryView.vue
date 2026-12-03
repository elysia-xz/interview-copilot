<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { useRouter } from 'vue-router'
import SessionList from '../components/history/SessionList.vue'
import EmptyState from '../components/common/EmptyState.vue'
import LoadingState from '../components/common/LoadingState.vue'
import { useSessionStore } from '../stores/session'
import { ApiError } from '../services/http'
import { SEARCH_DEBOUNCE_MS, createDebouncer } from '../services/debounce'

/**
 * 历史会话页（TASK-033）：列表 / 搜索（300ms 防抖）/ 归档过滤 / 分页 / 打开会话。
 *
 * 边界：置顶、归档、改名、删除、清空等**写操作**在 TASK-034，本页只做"查看与打开"。
 */
const router = useRouter()
const sessionStore = useSessionStore()

const keyword = ref('')
const archivedFilter = ref<'all' | 'active' | 'archived'>('active')
const page = ref(1)
const pageSize = 20
const error = ref<ApiError | null>(null)

/** 搜索防抖：停止输入 300 ms 后才请求一次（TASK-033）。 */
const searchDebouncer = createDebouncer(() => {
  void load(true)
}, SEARCH_DEBOUNCE_MS)

const totalPages = computed(() => Math.max(1, Math.ceil(sessionStore.total / pageSize)))
const isEmpty = computed(
  () => !sessionStore.loadingSessions && sessionStore.sessions.length === 0 && !error.value,
)

function archivedParam(): boolean | undefined {
  if (archivedFilter.value === 'active') {
    return false
  }
  if (archivedFilter.value === 'archived') {
    return true
  }
  return undefined
}

async function load(resetPage = false): Promise<void> {
  if (resetPage) {
    page.value = 1
  }
  error.value = null
  try {
    await sessionStore.loadSessions({
      page: page.value,
      size: pageSize,
      keyword: keyword.value.trim() || undefined,
      archived: archivedParam(),
    })
  } catch (e) {
    error.value = e instanceof ApiError ? e : new ApiError('COMMON_NETWORK_ERROR', '加载失败')
  }
}

/** 搜索输入：300 ms 防抖，只发一次请求。 */
function onKeywordInput(): void {
  searchDebouncer.trigger()
}

function clearKeyword(): void {
  // 清空应立即生效，不再等待防抖窗口
  searchDebouncer.cancel()
  keyword.value = ''
  void load(true)
}

function onArchivedChange(): void {
  void load(true)
}

function goPage(next: number): void {
  if (next < 1 || next > totalPages.value) {
    return
  }
  page.value = next
  void load()
}

async function openSession(id: number): Promise<void> {
  sessionStore.selectSession(id)
  try {
    await sessionStore.loadMessages(id)
  } catch {
    // 载入失败不阻塞跳转，问答页会呈现空/错误态
  }
  await router.push('/')
}

/** 会话被删除后刷新当前页（若当前页已空则回退一页）。 */
async function onRemoved(): Promise<void> {
  if (sessionStore.sessions.length === 0 && page.value > 1) {
    page.value -= 1
  }
  await load()
}

function goChat(): void {
  void router.push('/')
}

onMounted(() => {
  void load(true)
})

onBeforeUnmount(() => {
  searchDebouncer.cancel()
})

// 归档筛选变更时不需要 watch（已在事件里处理），这里只保证组件重建后状态一致
watch(archivedFilter, () => {
  page.value = 1
})
</script>

<template>
  <section class="history-page">
    <header class="history-page__header">
      <h2>历史</h2>
      <span class="history-page__hint">已保存的问答会话（本地 SQLite）</span>
      <div class="history-page__spacer" />
      <el-button size="small" type="primary" @click="goChat">去提问</el-button>
    </header>

    <div class="history-page__toolbar">
      <el-input
        v-model="keyword"
        class="history-page__search"
        placeholder="搜索会话标题…"
        clearable
        :prefix-icon="undefined"
        @input="onKeywordInput"
        @clear="clearKeyword"
      />
      <el-radio-group v-model="archivedFilter" size="small" @change="onArchivedChange">
        <el-radio-button value="active">未归档</el-radio-button>
        <el-radio-button value="archived">已归档</el-radio-button>
        <el-radio-button value="all">全部</el-radio-button>
      </el-radio-group>
    </div>

    <!-- 加载态 -->
    <div v-if="sessionStore.loadingSessions" class="history-page__state">
      <LoadingState label="正在加载历史会话…" :rows="4" />
    </div>

    <!-- 错误态 -->
    <el-alert
      v-else-if="error"
      class="history-page__state"
      type="error"
      show-icon
      :closable="false"
      :title="`加载失败：${error.code}`"
    >
      <div class="history-page__error">
        <span>{{ error.message }}</span>
        <el-button size="small" type="primary" plain @click="load(false)">重试</el-button>
      </div>
    </el-alert>

    <!-- 空态 -->
    <EmptyState
      v-else-if="isEmpty"
      :variant="keyword ? 'empty' : 'guide'"
      :title="keyword ? '没有匹配的会话' : '暂无历史会话'"
      :description="
        keyword
          ? '试试更短的关键词，或清空搜索查看全部会话。'
          : '完成一次问答后，会话会自动保存在本地，重启应用后仍然可查。'
      "
    >
      <el-button size="small" @click="keyword ? clearKeyword() : goChat()">
        {{ keyword ? '清空搜索' : '去提问' }}
      </el-button>
    </EmptyState>

    <!-- 列表 -->
    <template v-else>
      <SessionList
        :sessions="sessionStore.sessions"
        :current-session-id="sessionStore.currentSessionId"
        @open="openSession"
        @removed="onRemoved"
      />
      <footer v-if="totalPages > 1" class="history-page__pager">
        <el-pagination
          layout="prev, pager, next, total"
          :current-page="page"
          :page-size="pageSize"
          :total="sessionStore.total"
          small
          @current-change="goPage"
        />
      </footer>
    </template>
  </section>
</template>

<style scoped>
.history-page {
  display: flex;
  flex-direction: column;
  height: 100%;
  min-height: 0;
  padding: 12px 20px 16px;
  overflow-y: auto;
}

.history-page__header {
  display: flex;
  align-items: baseline;
  gap: 12px;
}

.history-page__header h2 {
  font-size: 16px;
}

.history-page__hint {
  font-size: 12px;
  color: var(--icp-text-muted);
}

.history-page__spacer {
  flex: 1;
}

.history-page__toolbar {
  display: flex;
  align-items: center;
  gap: 12px;
  margin: 12px 0;
}

.history-page__search {
  max-width: 320px;
}

.history-page__state {
  margin-top: 12px;
}

.history-page__error {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  font-size: 12px;
}

.history-page__pager {
  margin-top: 12px;
  display: flex;
  justify-content: center;
}
</style>
