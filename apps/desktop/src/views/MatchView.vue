<script setup lang="ts">
/**
 * 匹配分析页（TASK-074）。
 *
 * 输入一份简历 + 一个岗位，展示五状态矩阵、证据与缺口问题：
 *  - 证据 chip 点击后展示事实内容与原文出处（不展示百分比/分数）；
 *  - 编辑个人事实或岗位要求后，点「重新匹配」即可重算并覆盖旧结果；
 *  - 匹配是本地确定性算法，不调用 AI。
 */
import { computed, onMounted, ref } from 'vue'
import { ElMessage } from 'element-plus'

import EmptyState from '../components/common/EmptyState.vue'
import LoadingState from '../components/common/LoadingState.vue'
import ErrorNotice from '../components/common/ErrorNotice.vue'
import { useErrorHandler } from '../composables/useErrorHandler'
import { ApiError } from '../services/http'
import {
  FACT_STATUS_META,
  listFacts,
  listResumes,
  type ProfileFact,
  type ResumeSummary,
} from '../services/profile-api'
import {
  REQUIREMENT_CATEGORY_LABELS,
  listJobs,
  type JobSummary,
} from '../services/job-api'
import {
  FOCUS_PRIORITY_LABELS,
  MATCH_STATUS_META,
  analyzeMatch,
  getLatestMatch,
  type MatchAnalysis,
} from '../services/match-api'

const { banner, present, clear, canRetry } = useErrorHandler()

const loading = ref(true)
const busy = ref<string | null>(null)
const resumes = ref<ResumeSummary[]>([])
const jobs = ref<JobSummary[]>([])
const resumeId = ref<number | null>(null)
const jobId = ref<number | null>(null)
const analysis = ref<MatchAnalysis | null>(null)
const facts = ref<ProfileFact[]>([])
const selectedFactId = ref<number | null>(null)

const canAnalyze = computed(() => resumeId.value !== null && jobId.value !== null)
const selectedFact = computed(
  () => facts.value.find((fact) => fact.id === selectedFactId.value) ?? null,
)

const summaryCards = computed(() => {
  const summary = analysis.value?.summary
  if (!summary) return []
  const counts: Record<string, number> = {
    MATCHED: summary.matched,
    PARTIALLY_MATCHED: summary.partiallyMatched,
    NEEDS_CONFIRMATION: summary.needsConfirmation,
    USER_CONFIRMED_GAP: summary.userConfirmedGap,
    NOT_EVIDENCED: summary.notEvidenced,
  }
  return ['MATCHED', 'PARTIALLY_MATCHED', 'NEEDS_CONFIRMATION', 'USER_CONFIRMED_GAP', 'NOT_EVIDENCED']
    .map((status) => ({
      status,
      count: counts[status] ?? 0,
      ...MATCH_STATUS_META[status],
    }))
})

function resetAnalysis(): void {
  analysis.value = null
  selectedFactId.value = null
  facts.value = []
}

async function loadFacts(): Promise<void> {
  if (resumeId.value === null) {
    facts.value = []
    return
  }
  try {
    facts.value = await listFacts(resumeId.value)
  } catch {
    facts.value = []
  }
}

async function loadLatest(): Promise<void> {
  if (!canAnalyze.value) {
    resetAnalysis()
    return
  }
  try {
    analysis.value = await getLatestMatch(resumeId.value as number, jobId.value as number)
    selectedFactId.value = null
    await loadFacts()
  } catch (error) {
    resetAnalysis()
    if (error instanceof ApiError && error.code === 'MATCH_NOT_READY') {
      return
    }
    present(error, 'banner')
  }
}

async function loadAll(): Promise<void> {
  loading.value = true
  clear()
  try {
    const [resumeList, jobList] = await Promise.all([listResumes(), listJobs()])
    resumes.value = resumeList
    jobs.value = jobList
    resumeId.value = (resumeList.find((item) => item.active) ?? resumeList[0])?.id ?? null
    jobId.value = (jobList.find((item) => item.active) ?? jobList[0])?.id ?? null
    await loadLatest()
  } catch (error) {
    resetAnalysis()
    present(error, 'banner')
  } finally {
    loading.value = false
  }
}

async function onSelectionChange(): Promise<void> {
  resetAnalysis()
  clear()
  await loadLatest()
}

async function runAnalyze(): Promise<void> {
  if (!canAnalyze.value) {
    ElMessage.warning('请先选择简历和岗位')
    return
  }
  busy.value = 'analyze'
  clear()
  try {
    analysis.value = await analyzeMatch(resumeId.value as number, jobId.value as number)
    selectedFactId.value = null
    await loadFacts()
    ElMessage.success('匹配完成')
  } catch (error) {
    present(error, 'banner')
  } finally {
    busy.value = null
  }
}

function openEvidence(factId: number): void {
  selectedFactId.value = factId
}

function closeEvidence(): void {
  selectedFactId.value = null
}

onMounted(loadAll)
</script>

<template>
  <section class="match-page">
    <header class="match-page__head">
      <h1>匹配分析</h1>
      <p class="match-page__hint">
        基于本机事实与岗位要求给出五状态与证据，不计算百分比，也不判断你“会不会”。编辑个人事实或岗位要求后，请点击「重新匹配」更新结果。
      </p>
    </header>

    <ErrorNotice v-if="banner" :error="banner" :show-retry="canRetry" @retry="loadAll" @close="clear" />

    <LoadingState v-if="loading" text="正在加载匹配数据…" />

    <template v-else>
      <div class="match-controls">
        <label class="match-control">
          <span>简历</span>
          <select v-model.number="resumeId" class="match-select" :disabled="resumes.length === 0" @change="onSelectionChange">
            <option v-for="resume in resumes" :key="resume.id" :value="resume.id">
              {{ resume.title }}{{ resume.active ? '（当前）' : '' }}
            </option>
          </select>
        </label>
        <label class="match-control">
          <span>岗位</span>
          <select v-model.number="jobId" class="match-select" :disabled="jobs.length === 0" @change="onSelectionChange">
            <option v-for="job in jobs" :key="job.id" :value="job.id">
              {{ job.title }}{{ job.active ? '（当前）' : '' }}
            </option>
          </select>
        </label>
        <el-button type="primary" :loading="busy === 'analyze'" :disabled="!canAnalyze" @click="runAnalyze">
          {{ analysis ? '重新匹配' : '开始匹配' }}
        </el-button>
      </div>

      <EmptyState
        v-if="!canAnalyze"
        variant="guide"
        title="请先准备简历和岗位"
        description="请先在「个人资料」导入并解析简历，在「岗位 JD」创建并确认岗位要求，再回来开始匹配。"
      />

      <EmptyState
        v-else-if="!analysis"
        variant="guide"
        title="还没有匹配结果"
        description="点击上方「开始匹配」，系统会在本机将岗位要求与已确认/待确认事实逐条比对；不会调用 AI，也不会生成百分比。"
      />

      <template v-else>
        <div class="match-summary" data-testid="match-summary">
          <div v-for="card in summaryCards" :key="card.status" class="summary-card">
            <span class="summary-card__count">{{ card.count }}</span>
            <span class="summary-card__label">{{ card.label }}</span>
          </div>
          <div class="summary-card summary-card--total">
            <span class="summary-card__count">{{ analysis.summary.total }}</span>
            <span class="summary-card__label">要求总数</span>
          </div>
        </div>

        <EmptyState
          v-if="analysis.items.length === 0"
          variant="guide"
          title="没有可匹配的岗位要求"
          description="当前岗位的要求可能都被拒绝或删除了；请到「岗位 JD」确认要求后再重新匹配。"
        />

        <div v-else class="match-matrix">
          <div class="match-row match-row--head">
            <span>岗位要求</span>
            <span>匹配状态</span>
            <span>证据与缺口</span>
          </div>
          <article
            v-for="item in analysis.items"
            :key="item.requirementId"
            class="match-row"
            :data-requirement-id="item.requirementId"
            :data-status="item.status"
          >
            <div class="match-row__requirement">
              <div class="match-row__title">
                <span class="category-chip">{{ REQUIREMENT_CATEGORY_LABELS[item.category] ?? item.category }}</span>
                <strong>{{ item.skill }}</strong>
              </div>
              <p v-if="item.level" class="match-row__meta">程度：{{ item.level }}</p>
              <p v-if="item.evidenceHint" class="match-row__meta">JD 原文：{{ item.evidenceHint }}</p>
            </div>

            <div class="match-row__status">
              <el-tag :type="MATCH_STATUS_META[item.status]?.type ?? 'info'">
                {{ MATCH_STATUS_META[item.status]?.label ?? item.status }}
              </el-tag>
              <p class="match-row__meta">{{ MATCH_STATUS_META[item.status]?.hint }}</p>
            </div>

            <div class="match-row__evidence">
              <div v-if="item.factIds.length > 0" class="evidence-list">
                <button
                  v-for="factId in item.factIds"
                  :key="factId"
                  type="button"
                  class="evidence-chip"
                  :class="{ 'evidence-chip--active': selectedFactId === factId }"
                  @click="openEvidence(factId)"
                >
                  查看原文 #{{ factId }}
                </button>
              </div>
              <span v-else class="match-row__none">暂无可核对证据</span>

              <p v-if="item.gapQuestion" class="match-row__gap">建议追问：{{ item.gapQuestion }}</p>
            </div>
          </article>
        </div>

        <section class="focus-section" data-testid="focus-section">
          <header class="focus-section__head">
            <h2>面试重点</h2>
            <p class="focus-section__hint">
              按岗位要求类别与匹配状态排序；每一项都能追溯到具体岗位要求，不展示百分比。
            </p>
          </header>
          <p v-if="analysis.focusNotice" class="focus-notice">{{ analysis.focusNotice }}</p>
          <ol v-else class="focus-list">
            <li
              v-for="focus in analysis.focus"
              :key="focus.requirementId"
              class="focus-item"
              :data-requirement-id="focus.requirementId"
              :data-priority-level="focus.priorityLevel"
            >
              <div class="focus-item__head">
                <span class="focus-priority">{{ FOCUS_PRIORITY_LABELS[focus.priorityLevel] ?? focus.priorityLevel }}</span>
                <span class="focus-item__rank">优先级 {{ focus.priority }}</span>
                <span class="category-chip">{{ REQUIREMENT_CATEGORY_LABELS[focus.category] ?? focus.category }}</span>
                <strong>{{ focus.skill }}</strong>
                <el-tag size="small" :type="MATCH_STATUS_META[focus.status]?.type ?? 'info'">
                  {{ MATCH_STATUS_META[focus.status]?.label ?? focus.status }}
                </el-tag>
              </div>
              <p class="focus-item__reason">{{ focus.reason }}</p>
              <p class="focus-item__question">建议准备：{{ focus.suggestedQuestion }}</p>
              <p class="focus-item__trace">对应岗位要求 #{{ focus.requirementId }}</p>
            </li>
          </ol>
        </section>
      </template>
    </template>

    <aside v-if="selectedFactId !== null" class="evidence-panel" :data-fact-id="selectedFactId">
      <header class="evidence-panel__head">
        <h2>证据原文</h2>
        <button type="button" class="evidence-panel__close" @click="closeEvidence">关闭</button>
      </header>
      <template v-if="selectedFact">
        <p class="evidence-panel__content">{{ selectedFact.content }}</p>
        <p v-if="selectedFact.excerpt" class="evidence-panel__excerpt">
          <strong>原文出处：</strong>{{ selectedFact.excerpt }}
        </p>
        <p v-else class="evidence-panel__hint">该事实没有原文摘录（可能由你手动补充）。</p>
        <p v-if="selectedFact.projectName" class="evidence-panel__meta">项目：{{ selectedFact.projectName }}</p>
        <p class="evidence-panel__meta">
          确认状态：{{ FACT_STATUS_META[selectedFact.confirmStatus]?.label ?? selectedFact.confirmStatus }}
        </p>
      </template>
      <p v-else class="evidence-panel__hint">证据 #{{ selectedFactId }} 的详情暂不可用（可能已失效）。</p>
    </aside>
  </section>
</template>

<style scoped>
.match-page {
  display: flex;
  flex-direction: column;
  gap: 16px;
  height: 100%;
  padding: 20px 24px;
  overflow: auto;
}

.match-page__head h1 {
  margin: 0 0 4px;
  font-size: 18px;
}

.match-page__hint {
  margin: 0;
  color: var(--el-text-color-secondary);
  font-size: 12px;
  line-height: 1.6;
}

.match-controls {
  display: flex;
  flex-wrap: wrap;
  align-items: flex-end;
  gap: 10px;
  padding: 12px 14px;
  border: 1px solid var(--el-border-color-lighter);
  border-radius: 8px;
}

.match-control {
  display: flex;
  flex-direction: column;
  gap: 4px;
  color: var(--el-text-color-secondary);
  font-size: 12px;
}

.match-select {
  min-width: 200px;
  height: 32px;
  padding: 0 8px;
  border: 1px solid var(--el-border-color);
  border-radius: 4px;
  background: transparent;
  color: var(--el-text-color-primary);
  font-size: 13px;
}

.match-summary {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
}

.summary-card {
  display: flex;
  flex-direction: column;
  min-width: 112px;
  padding: 8px 12px;
  border: 1px solid var(--el-border-color-lighter);
  border-radius: 8px;
  background: var(--el-fill-color-blank);
}

.summary-card--total {
  margin-left: auto;
}

.summary-card__count {
  font-size: 20px;
  font-weight: 600;
  line-height: 1.2;
}

.summary-card__label {
  color: var(--el-text-color-secondary);
  font-size: 11px;
}

.match-matrix {
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.match-row {
  display: grid;
  grid-template-columns: minmax(0, 1.15fr) minmax(0, 0.75fr) minmax(0, 1.1fr);
  gap: 12px;
  align-items: start;
  padding: 10px 12px;
  border: 1px solid var(--el-border-color-lighter);
  border-radius: 8px;
  background: var(--el-bg-color);
}

.match-row--head {
  padding: 6px 12px;
  background: var(--el-fill-color-light);
  color: var(--el-text-color-secondary);
  font-size: 11px;
  font-weight: 600;
}

.match-row__title {
  display: flex;
  align-items: center;
  gap: 6px;
  font-size: 13px;
}

.category-chip {
  padding: 1px 6px;
  border-radius: 4px;
  background: var(--el-fill-color-light);
  color: var(--el-text-color-secondary);
  font-size: 11px;
}

.match-row__meta {
  margin: 4px 0 0;
  color: var(--el-text-color-secondary);
  font-size: 11px;
  line-height: 1.5;
}

.match-row__none {
  color: var(--el-text-color-placeholder);
  font-size: 12px;
}

.match-row__gap {
  margin: 6px 0 0;
  padding: 6px 8px;
  border-left: 2px solid var(--el-color-warning);
  background: var(--el-color-warning-light-9);
  color: var(--el-text-color-regular);
  font-size: 12px;
  line-height: 1.5;
}

.evidence-list {
  display: flex;
  flex-wrap: wrap;
  gap: 4px;
}

.evidence-chip {
  padding: 2px 7px;
  border: 1px solid var(--el-color-primary-light-7);
  border-radius: 10px;
  background: var(--el-color-primary-light-9);
  color: var(--el-color-primary);
  font-size: 11px;
  cursor: pointer;
}

.evidence-chip--active {
  border-color: var(--el-color-primary);
  background: var(--el-color-primary-light-7);
}

.evidence-panel {
  padding: 12px 14px;
  border: 1px solid var(--el-color-primary-light-7);
  border-radius: 8px;
  background: var(--el-color-primary-light-9);
}

.evidence-panel__head {
  display: flex;
  align-items: center;
  justify-content: space-between;
}

.evidence-panel__head h2 {
  margin: 0;
  font-size: 13px;
}

.evidence-panel__close {
  border: none;
  background: transparent;
  color: var(--el-color-primary);
  font-size: 12px;
  cursor: pointer;
}

.evidence-panel__content {
  margin: 8px 0 4px;
  font-size: 13px;
  line-height: 1.6;
}

.evidence-panel__excerpt {
  margin: 4px 0;
  padding: 6px 8px;
  border-left: 2px solid var(--el-color-primary);
  background: var(--el-bg-color);
  font-size: 12px;
  line-height: 1.6;
}

.evidence-panel__meta,
.evidence-panel__hint {
  margin: 4px 0 0;
  color: var(--el-text-color-secondary);
  font-size: 11px;
}

.focus-section {
  display: flex;
  flex-direction: column;
  gap: 8px;
  padding: 12px 14px;
  border: 1px solid var(--el-border-color-lighter);
  border-radius: 8px;
}

.focus-section__head h2 {
  margin: 0 0 2px;
  font-size: 14px;
}

.focus-section__hint {
  margin: 0;
  color: var(--el-text-color-secondary);
  font-size: 11px;
}

.focus-notice {
  margin: 0;
  padding: 8px 10px;
  border-left: 2px solid var(--el-color-warning);
  background: var(--el-color-warning-light-9);
  color: var(--el-text-color-regular);
  font-size: 12px;
  line-height: 1.6;
}

.focus-list {
  display: flex;
  flex-direction: column;
  gap: 8px;
  margin: 0;
  padding: 0;
  list-style: none;
}

.focus-item {
  padding: 8px 10px;
  border: 1px solid var(--el-border-color-lighter);
  border-radius: 6px;
  background: var(--el-fill-color-blank);
}

.focus-item__head {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 6px;
  font-size: 13px;
}

.focus-priority {
  padding: 1px 7px;
  border-radius: 4px;
  background: var(--el-color-primary-light-9);
  color: var(--el-color-primary);
  font-size: 11px;
  font-weight: 600;
}

.focus-item__rank {
  color: var(--el-text-color-secondary);
  font-size: 11px;
}

.focus-item__reason {
  margin: 6px 0 0;
  font-size: 12px;
  line-height: 1.6;
}

.focus-item__question {
  margin: 4px 0 0;
  color: var(--el-text-color-regular);
  font-size: 12px;
  line-height: 1.6;
}

.focus-item__trace {
  margin: 4px 0 0;
  color: var(--el-text-color-secondary);
  font-size: 11px;
}

@media (max-width: 1000px) {
  .match-row {
    grid-template-columns: 1fr;
  }

  .match-row--head {
    display: none;
  }
}
</style>
