<script setup lang="ts">
/**
 * 个人资料中心（TASK-069）。
 *
 * 目的：让用户能**看见** V0.2 的能力——导入简历、解析成事实、逐条确认/拒绝/修正。
 * 设计约束（ADR-022/023）：
 *  - 解析结果默认「待确认」，界面用徽标显式提示"未经确认不可作为面试依据"；
 *  - 每条事实展示它在简历原文中的出处（excerpt），用户可对照；
 *  - 文件导入走 `input type=file` + FormData，不经过 IPC。
 */
import { computed, onMounted, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'

import EmptyState from '../components/common/EmptyState.vue'
import LoadingState from '../components/common/LoadingState.vue'
import ErrorNotice from '../components/common/ErrorNotice.vue'
import {
  FACT_CATEGORY_LABELS,
  FACT_STATUS_META,
  activateResume,
  confirmFact,
  createResume,
  deleteFact,
  deleteResume,
  importResumeFile,
  listFacts,
  listResumes,
  parseResume,
  updateFact,
  type ProfileFact,
  type ResumeSummary,
} from '../services/profile-api'
import { useErrorHandler } from '../composables/useErrorHandler'

const { banner, present, clear, canRetry } = useErrorHandler()

const loading = ref(true)
const busy = ref<null | 'import' | 'parse' | 'text'>(null)
const resumes = ref<ResumeSummary[]>([])
const currentId = ref<number | null>(null)
const facts = ref<ProfileFact[]>([])
const factsLoading = ref(false)
const statusFilter = ref<string>('')

const pasteTitle = ref('')
const pasteContent = ref('')
const fileInput = ref<HTMLInputElement | null>(null)

const current = computed(() => resumes.value.find((r) => r.id === currentId.value) ?? null)
const pendingCount = computed(() => facts.value.filter((f) => f.confirmStatus === 'PENDING').length)
const confirmedCount = computed(() => facts.value.filter((f) => f.confirmStatus === 'CONFIRMED').length)

async function refreshResumes(): Promise<void> {
  resumes.value = await listResumes()
  if (currentId.value === null && resumes.value.length > 0) {
    currentId.value = (resumes.value.find((r) => r.active) ?? resumes.value[0]).id
  }
  if (currentId.value !== null && !resumes.value.some((r) => r.id === currentId.value)) {
    currentId.value = resumes.value[0]?.id ?? null
  }
}

async function refreshFacts(): Promise<void> {
  if (currentId.value === null) {
    facts.value = []
    return
  }
  factsLoading.value = true
  try {
    facts.value = await listFacts(currentId.value, statusFilter.value || undefined)
  } finally {
    factsLoading.value = false
  }
}

async function load(): Promise<void> {
  loading.value = true
  clear()
  try {
    await refreshResumes()
    await refreshFacts()
  } catch (e) {
    present(e, 'banner')
  } finally {
    loading.value = false
  }
}

function pickFile(): void {
  fileInput.value?.click()
}

async function onFileChange(event: Event): Promise<void> {
  const input = event.target as HTMLInputElement
  const file = input.files?.[0]
  input.value = ''
  if (!file) return
  busy.value = 'import'
  clear()
  try {
    const created = await importResumeFile(file)
    ElMessage.success(`已导入「${created.title}」`)
    await refreshResumes()
    currentId.value = created.id
    await refreshFacts()
  } catch (e) {
    present(e, 'banner')
  } finally {
    busy.value = null
  }
}

async function submitText(): Promise<void> {
  if (!pasteContent.value.trim()) {
    ElMessage.warning('请先粘贴简历内容')
    return
  }
  busy.value = 'text'
  clear()
  try {
    const created = await createResume(pasteTitle.value.trim() || '粘贴的简历', pasteContent.value)
    ElMessage.success('已保存文本简历')
    pasteTitle.value = ''
    pasteContent.value = ''
    await refreshResumes()
    currentId.value = created.id
    await refreshFacts()
  } catch (e) {
    present(e, 'banner')
  } finally {
    busy.value = null
  }
}

async function doParse(): Promise<void> {
  if (currentId.value === null) return
  if (facts.value.length > 0) {
    const ok = await ElMessageBox.confirm(
      '重新解析会替换「待确认」的抽取结果；已确认的事不会被删除。继续？',
      '重新解析',
      { type: 'warning', confirmButtonText: '继续', cancelButtonText: '取消' },
    ).catch(() => false)
    if (!ok) return
  }
  busy.value = 'parse'
  clear()
  try {
    const summary = await parseResume(currentId.value)
    ElMessage.success(
      `解析完成：工作 ${summary.works} 条、项目 ${summary.projects} 条、事实 ${summary.facts} 条（待确认）`,
    )
    await refreshResumes()
    await refreshFacts()
  } catch (e) {
    present(e, 'banner')
  } finally {
    busy.value = null
  }
}

async function setStatus(fact: ProfileFact, status: 'CONFIRMED' | 'REJECTED'): Promise<void> {
  clear()
  try {
    await confirmFact(fact.id, status)
    await refreshFacts()
  } catch (e) {
    present(e, 'banner')
  }
}

async function editFact(fact: ProfileFact): Promise<void> {
  const result = await ElMessageBox.prompt('修正后的事实（仅写你确实做过的内容）', '修正事实', {
    inputValue: fact.content,
    inputValidator: (value: string) => (value.trim().length > 0 && value.trim().length <= 500) || '1–500 字',
    confirmButtonText: '保存',
    cancelButtonText: '取消',
  }).catch(() => null)
  if (!result) return
  clear()
  try {
    await updateFact(fact.id, result.value.trim(), fact.category)
    ElMessage.success('已保存为「已确认」，旧内容已失效')
    await refreshFacts()
  } catch (e) {
    present(e, 'banner')
  }
}

async function removeFact(fact: ProfileFact): Promise<void> {
  const ok = await ElMessageBox.confirm('删除后该事实不再用于回答，且不可恢复。继续？', '删除事实', {
    type: 'warning',
    confirmButtonText: '删除',
    cancelButtonText: '取消',
  }).catch(() => false)
  if (!ok) return
  clear()
  try {
    await deleteFact(fact.id)
    await refreshFacts()
  } catch (e) {
    present(e, 'banner')
  }
}

async function selectResume(id: number): Promise<void> {
  currentId.value = id
  await refreshFacts()
}

async function setActive(id: number): Promise<void> {
  clear()
  try {
    await activateResume(id)
    await refreshResumes()
  } catch (e) {
    present(e, 'banner')
  }
}

async function removeResume(resume: ResumeSummary): Promise<void> {
  const ok = await ElMessageBox.confirm(
    `删除「${resume.title}」会同时删除它抽取出的全部事实，且不可恢复。继续？`,
    '删除简历',
    { type: 'warning', confirmButtonText: '删除', cancelButtonText: '取消' },
  ).catch(() => false)
  if (!ok) return
  clear()
  try {
    await deleteResume(resume.id)
    ElMessage.success('已删除')
    await load()
  } catch (e) {
    present(e, 'banner')
  }
}

onMounted(load)
</script>

<template>
  <section class="profile-page">
    <header class="profile-page__head">
      <h1>个人资料</h1>
      <p class="profile-page__hint">
        简历只保存在本机。解析出的每条事实都需要你确认后才会被当作“你做过的事”，未确认内容不会被当成已确认经历。
      </p>
    </header>

    <ErrorNotice v-if="banner" :error="banner" :show-retry="canRetry" @retry="load" @close="clear" />

    <LoadingState v-if="loading" text="正在加载个人资料…" />

    <template v-else>
      <!-- 导入区 -->
      <div class="profile-page__import">
        <div class="import-card">
          <h2>导入简历文件</h2>
          <p class="import-card__hint">支持 PDF、DOCX、TXT，单个文件不超过 5 MB。</p>
          <el-button :loading="busy === 'import'" @click="pickFile">选择文件</el-button>
          <input ref="fileInput" type="file" accept=".pdf,.docx,.txt" hidden @change="onFileChange" />
        </div>

        <div class="import-card import-card--wide">
          <h2>或直接粘贴简历文本</h2>
          <el-input v-model="pasteTitle" placeholder="标题（可留空）" class="import-card__title" />
          <el-input
            v-model="pasteContent"
            type="textarea"
            :rows="4"
            placeholder="把简历内容粘贴到这里，例如工作经历、项目经历、技术栈…"
          />
          <el-button type="primary" :loading="busy === 'text'" @click="submitText">保存文本简历</el-button>
        </div>
      </div>

      <EmptyState
        v-if="resumes.length === 0"
        variant="guide"
        title="还没有简历"
        description="先导入一份简历，解析后就能看到「待确认」的个人事实。"
      />

      <div v-else class="profile-page__body">
        <!-- 简历列表 -->
        <aside class="resume-list">
          <h2>我的简历（{{ resumes.length }}）</h2>
          <button
            v-for="resume in resumes"
            :key="resume.id"
            class="resume-item"
            :class="{ 'resume-item--active': resume.id === currentId }"
            type="button"
            @click="selectResume(resume.id)"
          >
            <span class="resume-item__title">{{ resume.title }}</span>
            <span class="resume-item__meta">
              {{ resume.sourceType }} · {{ resume.parseStatus === 'FAILED' ? '解析失败' : '已就绪' }}
              <template v-if="resume.active"> · 当前使用</template>
            </span>
          </button>
        </aside>

        <!-- 事实区 -->
        <div class="facts">
          <header class="facts__head">
            <div>
              <h2>{{ current?.title ?? '选择左侧简历' }}</h2>
              <p class="facts__hint" v-if="current?.parseError">{{ current.parseError }}</p>
              <p class="facts__hint" v-else>
                待确认 <strong>{{ pendingCount }}</strong> 条 · 已确认 <strong>{{ confirmedCount }}</strong> 条
              </p>
            </div>
            <div class="facts__actions">
              <el-select v-model="statusFilter" placeholder="全部状态" clearable style="width: 130px" @change="refreshFacts">
                <el-option label="待确认" value="PENDING" />
                <el-option label="已确认" value="CONFIRMED" />
                <el-option label="已拒绝" value="REJECTED" />
              </el-select>
              <el-button v-if="current && !current.active" @click="setActive(current.id)">设为当前使用</el-button>
              <el-button :loading="busy === 'parse'" type="primary" @click="doParse">
                {{ facts.length === 0 ? '解析简历' : '重新解析' }}
              </el-button>
              <el-button v-if="current" text type="danger" @click="removeResume(current)">删除</el-button>
            </div>
          </header>

          <LoadingState v-if="factsLoading" text="正在加载事实…" />

          <EmptyState
            v-else-if="facts.length === 0"
            variant="guide"
            title="还没有抽取结果"
            description="点击右上角「解析简历」，系统会从简历里提取工作经历、项目和可核对的事实（默认待确认）。"
          />

          <ul v-else class="fact-list">
            <li v-for="fact in facts" :key="fact.id" class="fact-item">
              <div class="fact-item__head">
                <el-tag size="small" :type="FACT_STATUS_META[fact.confirmStatus]?.type ?? 'info'">
                  {{ FACT_STATUS_META[fact.confirmStatus]?.label ?? fact.confirmStatus }}
                </el-tag>
                <span class="fact-item__category">{{ FACT_CATEGORY_LABELS[fact.category] ?? fact.category }}</span>
                <span v-if="fact.projectName" class="fact-item__project">· {{ fact.projectName }}</span>
              </div>

              <p class="fact-item__content">{{ fact.content }}</p>

              <p v-if="fact.excerpt" class="fact-item__source">
                出处：<span>{{ fact.excerpt }}</span>
              </p>

              <div class="fact-item__actions">
                <el-button v-if="fact.confirmStatus !== 'CONFIRMED'" size="small" type="success" @click="setStatus(fact, 'CONFIRMED')">
                  确认
                </el-button>
                <el-button v-if="fact.confirmStatus !== 'REJECTED'" size="small" @click="setStatus(fact, 'REJECTED')">
                  拒绝
                </el-button>
                <el-button size="small" text @click="editFact(fact)">修正</el-button>
                <el-button size="small" text type="danger" @click="removeFact(fact)">删除</el-button>
              </div>
            </li>
          </ul>
        </div>
      </div>
    </template>
  </section>
</template>

<style scoped>
.profile-page {
  display: flex;
  flex-direction: column;
  gap: 16px;
  height: 100%;
  padding: 20px 24px;
  overflow: auto;
}

.profile-page__head h1 {
  margin: 0 0 4px;
  font-size: 18px;
}

.profile-page__hint {
  margin: 0;
  color: var(--el-text-color-secondary);
  font-size: 12px;
}

.profile-page__import {
  display: grid;
  grid-template-columns: 240px 1fr;
  gap: 12px;
}

.import-card {
  display: flex;
  flex-direction: column;
  gap: 8px;
  padding: 12px 14px;
  border: 1px solid var(--el-border-color-lighter);
  border-radius: 8px;
}

.import-card h2 {
  margin: 0;
  font-size: 13px;
  font-weight: 600;
}

.import-card__hint {
  margin: 0;
  color: var(--el-text-color-secondary);
  font-size: 12px;
}

.import-card__title {
  max-width: 280px;
}

.profile-page__body {
  display: grid;
  grid-template-columns: 240px 1fr;
  gap: 16px;
  min-height: 0;
}

.resume-list {
  display: flex;
  flex-direction: column;
  gap: 6px;
}

.resume-list h2 {
  margin: 0 0 4px;
  font-size: 13px;
  font-weight: 600;
}

.resume-item {
  display: flex;
  flex-direction: column;
  gap: 2px;
  padding: 8px 10px;
  border: 1px solid var(--el-border-color-lighter);
  border-radius: 6px;
  background: transparent;
  text-align: left;
  cursor: pointer;
}

.resume-item--active {
  border-color: var(--el-color-primary);
  background: var(--el-color-primary-light-9);
}

.resume-item__title {
  font-size: 13px;
}

.resume-item__meta {
  color: var(--el-text-color-secondary);
  font-size: 11px;
}

.facts {
  display: flex;
  flex-direction: column;
  gap: 10px;
  min-width: 0;
}

.facts__head {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 12px;
}

.facts__head h2 {
  margin: 0 0 2px;
  font-size: 15px;
}

.facts__hint {
  margin: 0;
  color: var(--el-text-color-secondary);
  font-size: 12px;
}

.facts__actions {
  display: flex;
  gap: 8px;
}

.fact-list {
  display: flex;
  flex-direction: column;
  gap: 8px;
  margin: 0;
  padding: 0;
  list-style: none;
}

.fact-item {
  display: flex;
  flex-direction: column;
  gap: 6px;
  padding: 10px 12px;
  border: 1px solid var(--el-border-color-lighter);
  border-radius: 8px;
}

.fact-item__head {
  display: flex;
  align-items: center;
  gap: 8px;
  font-size: 12px;
}

.fact-item__category {
  font-weight: 600;
}

.fact-item__project {
  color: var(--el-text-color-secondary);
}

.fact-item__content {
  margin: 0;
  font-size: 13px;
  line-height: 1.6;
}

.fact-item__source {
  margin: 0;
  color: var(--el-text-color-secondary);
  font-size: 12px;
}

.fact-item__source span {
  font-style: italic;
}

.fact-item__actions {
  display: flex;
  gap: 4px;
}
</style>
