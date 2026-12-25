<script setup lang="ts">
/**
 * 岗位 JD 管理（TASK-072）。
 *
 * 目标：让用户完成「粘贴/上传 JD → 保存 → 触发解析 → 按必备/加分分列复核与纠正」。
 * 设计约束（ADR-021/022）：
 *  - 解析结果一律先进入「待确认」，用户可改类别、改内容、确认/拒绝/删除；
 *  - 类别选择直接决定要求所在列；保存后写入 `job_requirement` 并立即生效；
 *  - 文件导入走 `input type=file` + FormData，不新增 IPC 通道；不读取个人资料表。
 */
import { computed, onMounted, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'

import EmptyState from '../components/common/EmptyState.vue'
import LoadingState from '../components/common/LoadingState.vue'
import ErrorNotice from '../components/common/ErrorNotice.vue'
import { useErrorHandler } from '../composables/useErrorHandler'
import {
  JOB_PARSE_STATUS_META,
  REQUIREMENT_CATEGORIES,
  REQUIREMENT_STATUS_META,
  SENIORITY_OPTIONS,
  activateJob,
  addRequirement,
  confirmRequirement,
  createJob,
  deleteJob,
  deleteRequirement,
  getJob,
  importJobFile,
  listJobs,
  parseJob,
  updateJob,
  updateRequirement,
  type JobDetail,
  type JobRequirement,
  type JobSummary,
} from '../services/job-api'

const { banner, present, clear, canRetry } = useErrorHandler()

const loading = ref(true)
const busy = ref<string | null>(null)
const jobs = ref<JobSummary[]>([])
const currentId = ref<number | null>(null)
const detail = ref<JobDetail | null>(null)
const detailLoading = ref(false)

const pasteTitle = ref('')
const pasteCompany = ref('')
const pasteText = ref('')
const fileInput = ref<HTMLInputElement | null>(null)

const jobTitle = ref('')
const jobCompany = ref('')
const jobRawText = ref('')
const jobSeniority = ref('')
const jobYears = ref<number | null>(null)
const jobDomain = ref('')

const addCategory = ref('MUST')
const addSkill = ref('')
const addLevel = ref('')

const current = computed(() => jobs.value.find((job) => job.id === currentId.value) ?? detail.value?.job ?? null)
const requirementTotal = computed(() => detail.value?.requirements.length ?? 0)

function requirementsOf(category: string): JobRequirement[] {
  return detail.value?.requirements.filter((item) => item.category === category) ?? []
}

function syncJobForm(job: JobSummary | null): void {
  jobTitle.value = job?.title ?? ''
  jobCompany.value = job?.company ?? ''
  jobRawText.value = job?.rawText ?? ''
  jobSeniority.value = job?.seniority ?? ''
  jobYears.value = job?.yearsRequired ?? null
  jobDomain.value = job?.domain ?? ''
}

function replaceRequirement(updated: JobRequirement): void {
  if (!detail.value) return
  const index = detail.value.requirements.findIndex((item) => item.id === updated.id)
  if (index >= 0) {
    detail.value.requirements[index] = updated
  }
}

async function refreshJobs(): Promise<void> {
  jobs.value = await listJobs()
  if (currentId.value === null) {
    const preferred = jobs.value.find((job) => job.active) ?? jobs.value[0]
    currentId.value = preferred?.id ?? null
  }
  if (currentId.value !== null && !jobs.value.some((job) => job.id === currentId.value)) {
    currentId.value = jobs.value[0]?.id ?? null
  }
  if (currentId.value === null) {
    detail.value = null
    syncJobForm(null)
  }
}

async function loadDetail(): Promise<void> {
  if (currentId.value === null) {
    detail.value = null
    syncJobForm(null)
    return
  }
  detailLoading.value = true
  try {
    detail.value = await getJob(currentId.value)
    syncJobForm(detail.value.job)
  } finally {
    detailLoading.value = false
  }
}

async function load(): Promise<void> {
  loading.value = true
  clear()
  try {
    await refreshJobs()
    await loadDetail()
  } catch (error) {
    present(error, 'banner')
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
    const created = await importJobFile(file)
    ElMessage.success(`已导入「${created.job.title}」`)
    await refreshJobs()
    currentId.value = created.job.id
    detail.value = created
    syncJobForm(created.job)
  } catch (error) {
    present(error, 'banner')
  } finally {
    busy.value = null
  }
}

async function submitPaste(withParse: boolean): Promise<void> {
  if (!pasteTitle.value.trim()) {
    ElMessage.warning('请填写岗位名称')
    return
  }
  if (!pasteText.value.trim()) {
    ElMessage.warning('请粘贴 JD 内容')
    return
  }
  busy.value = 'create'
  clear()
  try {
    const created = await createJob({
      title: pasteTitle.value.trim(),
      company: pasteCompany.value.trim() || null,
      rawText: pasteText.value,
    })
    pasteTitle.value = ''
    pasteCompany.value = ''
    pasteText.value = ''
    ElMessage.success('已保存岗位 JD')
    await refreshJobs()
    currentId.value = created.job.id
    detail.value = created
    syncJobForm(created.job)
    if (withParse) {
      await doParse(created.job.id, false)
    }
  } catch (error) {
    present(error, 'banner')
  } finally {
    busy.value = null
  }
}

async function doParse(jobId?: number, shouldConfirm = true): Promise<void> {
  const id = jobId ?? currentId.value
  if (id === null) return
  const target = jobs.value.find((job) => job.id === id) ?? detail.value?.job
  if (!target?.rawText?.trim()) {
    ElMessage.warning('该岗位没有 JD 原文，请先粘贴或上传')
    return
  }
  if (shouldConfirm && (detail.value?.requirements.length ?? 0) > 0) {
    const ok = await ElMessageBox.confirm(
      '重新解析会替换「待确认」的要求；已确认/已拒绝的要求会保留。继续？',
      '重新解析 JD',
      { type: 'warning', confirmButtonText: '继续', cancelButtonText: '取消' },
    ).catch(() => false)
    if (!ok) return
  }
  busy.value = 'parse'
  clear()
  try {
    const parsed = await parseJob(id)
    detail.value = parsed
    currentId.value = parsed.job.id
    syncJobForm(parsed.job)
    await refreshJobs()
    ElMessage.success(`解析完成：${parsed.requirements.length} 条要求（待确认）`)
  } catch (error) {
    present(error, 'banner')
    // 解析失败时后端已把 parse_status 置为 FAILED，刷新以呈现真实状态
    try {
      await refreshJobs()
      await loadDetail()
    } catch {
      // 保留原始解析错误横幅
    }
  } finally {
    busy.value = null
  }
}

async function selectJob(id: number): Promise<void> {
  if (currentId.value === id) return
  currentId.value = id
  clear()
  try {
    await loadDetail()
  } catch (error) {
    present(error, 'banner')
  }
}

async function setActive(jobId: number): Promise<void> {
  clear()
  try {
    await activateJob(jobId)
    await refreshJobs()
    await loadDetail()
    ElMessage.success('已设为当前目标岗位')
  } catch (error) {
    present(error, 'banner')
  }
}

async function removeJob(job: JobSummary): Promise<void> {
  const ok = await ElMessageBox.confirm(
    `删除「${job.title}」会同时删除它的全部要求，且不可恢复。继续？`,
    '删除岗位',
    { type: 'warning', confirmButtonText: '删除', cancelButtonText: '取消' },
  ).catch(() => false)
  if (!ok) return
  clear()
  try {
    await deleteJob(job.id)
    ElMessage.success('已删除')
    await refreshJobs()
    await loadDetail()
  } catch (error) {
    present(error, 'banner')
  }
}

async function saveJobInfo(): Promise<void> {
  if (!detail.value) return
  if (!jobTitle.value.trim()) {
    ElMessage.warning('岗位名称不能为空')
    return
  }
  busy.value = 'save-job'
  clear()
  try {
    const updated = await updateJob(detail.value.job.id, {
      title: jobTitle.value.trim(),
      company: jobCompany.value.trim() || null,
      rawText: jobRawText.value,
      seniority: jobSeniority.value || null,
      yearsRequired: jobYears.value,
      domain: jobDomain.value.trim() || null,
    })
    detail.value = updated
    syncJobForm(updated.job)
    await refreshJobs()
    ElMessage.success('岗位信息已保存')
  } catch (error) {
    present(error, 'banner')
  } finally {
    busy.value = null
  }
}

async function submitAddRequirement(): Promise<void> {
  if (!detail.value) return
  if (!addSkill.value.trim()) {
    ElMessage.warning('请填写要求内容')
    return
  }
  busy.value = 'add'
  clear()
  try {
    const created = await addRequirement(detail.value.job.id, {
      category: addCategory.value,
      skill: addSkill.value.trim(),
      level: addLevel.value.trim() || null,
    })
    detail.value.requirements.push(created)
    detail.value.job.requirementCount = detail.value.requirements.length
    addSkill.value = ''
    addLevel.value = ''
    ElMessage.success('已添加要求（待确认）')
  } catch (error) {
    present(error, 'banner')
  } finally {
    busy.value = null
  }
}

async function saveRequirement(requirement: JobRequirement): Promise<void> {
  if (!requirement.skill.trim()) {
    ElMessage.warning('要求内容不能为空')
    return
  }
  busy.value = `save-${requirement.id}`
  clear()
  try {
    const updated = await updateRequirement(requirement.id, {
      category: requirement.category,
      skill: requirement.skill,
      level: requirement.level ?? null,
      evidenceHint: requirement.evidenceHint ?? null,
    })
    replaceRequirement(updated)
    ElMessage.success('要求已保存')
  } catch (error) {
    present(error, 'banner')
  } finally {
    busy.value = null
  }
}

async function setRequirementStatus(
  requirement: JobRequirement,
  status: 'CONFIRMED' | 'REJECTED',
): Promise<void> {
  clear()
  try {
    const updated = await confirmRequirement(requirement.id, status)
    replaceRequirement(updated)
  } catch (error) {
    present(error, 'banner')
  }
}

async function removeRequirement(requirement: JobRequirement): Promise<void> {
  const ok = await ElMessageBox.confirm('删除后该要求不再参与匹配与提问，且不可恢复。继续？', '删除要求', {
    type: 'warning',
    confirmButtonText: '删除',
    cancelButtonText: '取消',
  }).catch(() => false)
  if (!ok) return
  clear()
  try {
    await deleteRequirement(requirement.id)
    if (detail.value) {
      detail.value.requirements = detail.value.requirements.filter((item) => item.id !== requirement.id)
      detail.value.job.requirementCount = detail.value.requirements.length
    }
    ElMessage.success('已删除要求')
  } catch (error) {
    present(error, 'banner')
  }
}

onMounted(load)
</script>

<template>
  <section class="jobs-page">
    <header class="jobs-page__head">
      <h1>岗位 JD</h1>
      <p class="jobs-page__hint">
        粘贴或上传 JD 后触发解析。AI 抽取的要求默认“待确认”，请逐条核对；把「加分」误判成「必备」时可直接改类别并保存。
        岗位数据只保存在本机，不会写入简历或个人资料。
      </p>
    </header>

    <ErrorNotice v-if="banner" :error="banner" :show-retry="canRetry" @retry="load" @close="clear" />

    <LoadingState v-if="loading" text="正在加载岗位…" />

    <template v-else>
      <!-- 导入区 -->
      <div class="jobs-page__import">
        <div class="import-card">
          <h2>上传 JD 文件</h2>
          <p class="import-card__hint">支持 PDF、DOCX、TXT，单个文件不超过 5 MB。</p>
          <el-button :loading="busy === 'import'" @click="pickFile">选择文件</el-button>
          <input ref="fileInput" type="file" accept=".pdf,.docx,.txt" hidden @change="onFileChange" />
        </div>

        <div class="import-card import-card--wide">
          <h2>或直接粘贴 JD 文本</h2>
          <div class="import-card__row">
            <el-input v-model="pasteTitle" placeholder="岗位名称" class="import-card__title" />
            <el-input v-model="pasteCompany" placeholder="公司（可留空）" class="import-card__company" />
          </div>
          <el-input
            v-model="pasteText"
            type="textarea"
            :rows="4"
            placeholder="把岗位职责、任职要求、加分项等粘贴到这里…"
          />
          <div class="import-card__actions">
            <el-button
              type="primary"
              :loading="busy === 'create' || busy === 'parse'"
              @click="submitPaste(true)"
            >
              保存并解析
            </el-button>
            <el-button :loading="busy === 'create'" @click="submitPaste(false)">仅保存</el-button>
          </div>
        </div>
      </div>

      <EmptyState
        v-if="jobs.length === 0"
        variant="guide"
        title="还没有岗位 JD"
        description="粘贴或上传一份 JD 后，就能看到解析出的必备/加分要求，并逐条纠正与确认。"
      />

      <div v-else class="jobs-page__body">
        <!-- 岗位列表 -->
        <aside class="job-list">
          <h2>我的岗位（{{ jobs.length }}）</h2>
          <button
            v-for="job in jobs"
            :key="job.id"
            class="job-item"
            :class="{ 'job-item--active': job.id === currentId }"
            type="button"
            @click="selectJob(job.id)"
          >
            <span class="job-item__title">{{ job.title }}</span>
            <span v-if="job.company" class="job-item__company">{{ job.company }}</span>
            <span class="job-item__meta">
              <el-tag v-if="job.active" size="small" type="success">当前目标</el-tag>
              <el-tag size="small" :type="JOB_PARSE_STATUS_META[job.parseStatus]?.type ?? 'info'">
                {{ JOB_PARSE_STATUS_META[job.parseStatus]?.label ?? job.parseStatus }}
              </el-tag>
            </span>
            <span class="job-item__meta">{{ job.requirementCount }} 条要求</span>
          </button>
        </aside>

        <!-- 详情 -->
        <LoadingState v-if="detailLoading" text="正在加载岗位详情…" />

        <div v-else-if="detail" class="job-detail">
          <header class="job-detail__head">
            <div>
              <h2>{{ detail.job.title }}</h2>
              <p class="job-detail__hint">
                <el-tag size="small" :type="JOB_PARSE_STATUS_META[detail.job.parseStatus]?.type ?? 'info'">
                  {{ JOB_PARSE_STATUS_META[detail.job.parseStatus]?.label ?? detail.job.parseStatus }}
                </el-tag>
                <span>共 {{ requirementTotal }} 条要求</span>
                <span v-if="current?.active" class="job-detail__current">当前目标岗位</span>
              </p>
            </div>
            <div class="job-detail__actions">
              <el-button v-if="!detail.job.active" @click="setActive(detail.job.id)">设为当前目标</el-button>
              <el-button
                type="primary"
                :loading="busy === 'parse'"
                :disabled="!detail.job.rawText?.trim()"
                @click="doParse(detail.job.id, true)"
              >
                {{ requirementTotal === 0 ? '解析 JD' : '重新解析' }}
              </el-button>
              <el-button text type="danger" @click="removeJob(detail.job)">删除岗位</el-button>
            </div>
          </header>

          <!-- 岗位信息 -->
          <div class="job-info">
            <div class="job-info__grid">
              <label class="job-info__field">
                <span>岗位名称</span>
                <el-input v-model="jobTitle" placeholder="岗位名称" />
              </label>
              <label class="job-info__field">
                <span>公司</span>
                <el-input v-model="jobCompany" placeholder="公司（可留空）" />
              </label>
              <label class="job-info__field">
                <span>职级</span>
                <select v-model="jobSeniority" class="job-info__select">
                  <option value="">未设置</option>
                  <option v-for="option in SENIORITY_OPTIONS" :key="option.value" :value="option.value">
                    {{ option.label }}
                  </option>
                </select>
              </label>
              <label class="job-info__field job-info__field--small">
                <span>年限</span>
                <el-input-number v-model="jobYears" :min="0" :max="100" :step="1" controls-position="right" />
              </label>
              <label class="job-info__field">
                <span>领域</span>
                <el-input v-model="jobDomain" placeholder="业务/行业领域（可留空）" />
              </label>
            </div>
            <label class="job-info__field">
              <span>JD 原文</span>
              <el-input v-model="jobRawText" type="textarea" :rows="4" placeholder="JD 原文" />
            </label>
            <div class="job-info__actions">
              <el-button :loading="busy === 'save-job'" @click="saveJobInfo">保存岗位信息</el-button>
            </div>
          </div>

          <!-- 手动添加要求 -->
          <div class="add-requirement">
            <select v-model="addCategory" class="add-requirement__select" aria-label="要求类别">
              <option v-for="category in REQUIREMENT_CATEGORIES" :key="category.value" :value="category.value">
                {{ category.label }}
              </option>
            </select>
            <el-input v-model="addSkill" placeholder="要求内容（如：精通 Java）" class="add-requirement__skill" />
            <el-input v-model="addLevel" placeholder="程度（可空）" class="add-requirement__level" />
            <el-button :loading="busy === 'add'" @click="submitAddRequirement">添加要求</el-button>
          </div>

          <!-- 五类要求：必备/加分占两列，其余三类一行 -->
          <div class="requirements-grid">
            <section
              v-for="category in REQUIREMENT_CATEGORIES"
              :key="category.value"
              class="req-column"
              :class="`req-column--${category.value.toLowerCase()}`"
              :data-category="category.value"
            >
              <header class="req-column__head">
                <h3>{{ category.label }}</h3>
                <span class="req-column__count">{{ requirementsOf(category.value).length }}</span>
              </header>
              <p class="req-column__hint">{{ category.hint }}</p>

              <p v-if="requirementsOf(category.value).length === 0" class="req-column__empty">
                暂无{{ category.label }}要求
              </p>

              <article
                v-for="req in requirementsOf(category.value)"
                :key="req.id"
                class="requirement-card"
                :data-requirement-id="req.id"
              >
                <div class="requirement-card__head">
                  <el-tag
                    size="small"
                    :type="REQUIREMENT_STATUS_META[req.confirmStatus]?.type ?? 'info'"
                  >
                    {{ REQUIREMENT_STATUS_META[req.confirmStatus]?.label ?? req.confirmStatus }}
                  </el-tag>
                  <el-button text size="small" type="danger" @click="removeRequirement(req)">删除</el-button>
                </div>

                <label class="requirement-card__field">
                  <span>类别</span>
                  <select v-model="req.category" class="requirement-card__category">
                    <option
                      v-for="option in REQUIREMENT_CATEGORIES"
                      :key="option.value"
                      :value="option.value"
                    >
                      {{ option.label }}
                    </option>
                  </select>
                </label>

                <label class="requirement-card__field">
                  <span>要求</span>
                  <el-input v-model="req.skill" placeholder="要求内容" />
                </label>

                <label class="requirement-card__field">
                  <span>程度</span>
                  <el-input v-model="req.level" placeholder="如：精通 / 熟悉（可空）" />
                </label>

                <p v-if="req.evidenceHint" class="requirement-card__evidence">
                  出处：{{ req.evidenceHint }}
                </p>

                <div class="requirement-card__actions">
                  <el-button
                    size="small"
                    :loading="busy === `save-${req.id}`"
                    @click="saveRequirement(req)"
                  >
                    保存
                  </el-button>
                  <el-button
                    size="small"
                    type="success"
                    :disabled="req.confirmStatus === 'CONFIRMED'"
                    @click="setRequirementStatus(req, 'CONFIRMED')"
                  >
                    确认
                  </el-button>
                  <el-button
                    size="small"
                    :disabled="req.confirmStatus === 'REJECTED'"
                    @click="setRequirementStatus(req, 'REJECTED')"
                  >
                    拒绝
                  </el-button>
                </div>
              </article>
            </section>
          </div>

          <p class="job-detail__tip">
            提示：修改类别后卡片会立即移动到对应列，点击卡片内「保存」后才会写入本机数据库。
          </p>
        </div>
      </div>
    </template>
  </section>
</template>

<style scoped>
.jobs-page {
  display: flex;
  flex-direction: column;
  gap: 16px;
  height: 100%;
  padding: 20px 24px;
  overflow: auto;
}

.jobs-page__head h1 {
  margin: 0 0 4px;
  font-size: 18px;
}

.jobs-page__hint {
  margin: 0;
  color: var(--el-text-color-secondary);
  font-size: 12px;
  line-height: 1.6;
}

.jobs-page__import {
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

.import-card__row {
  display: flex;
  gap: 8px;
}

.import-card__title {
  max-width: 280px;
}

.import-card__company {
  max-width: 240px;
}

.import-card__actions {
  display: flex;
  gap: 8px;
}

.jobs-page__body {
  display: grid;
  grid-template-columns: 240px 1fr;
  gap: 16px;
  min-height: 0;
}

.job-list {
  display: flex;
  flex-direction: column;
  gap: 6px;
}

.job-list h2 {
  margin: 0 0 4px;
  font-size: 13px;
  font-weight: 600;
}

.job-item {
  display: flex;
  flex-direction: column;
  gap: 3px;
  padding: 8px 10px;
  border: 1px solid var(--el-border-color-lighter);
  border-radius: 6px;
  background: transparent;
  text-align: left;
  cursor: pointer;
}

.job-item--active {
  border-color: var(--el-color-primary);
  background: var(--el-color-primary-light-9);
}

.job-item__title {
  font-size: 13px;
  font-weight: 500;
}

.job-item__company {
  color: var(--el-text-color-secondary);
  font-size: 11px;
}

.job-item__meta {
  display: flex;
  align-items: center;
  gap: 4px;
  color: var(--el-text-color-secondary);
  font-size: 11px;
}

.job-detail {
  display: flex;
  flex-direction: column;
  gap: 12px;
  min-width: 0;
}

.job-detail__head {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 12px;
}

.job-detail__head h2 {
  margin: 0 0 4px;
  font-size: 15px;
}

.job-detail__hint {
  display: flex;
  align-items: center;
  gap: 8px;
  margin: 0;
  color: var(--el-text-color-secondary);
  font-size: 12px;
}

.job-detail__current {
  color: var(--el-color-success);
  font-weight: 600;
}

.job-detail__actions {
  display: flex;
  flex-wrap: wrap;
  justify-content: flex-end;
  gap: 8px;
}

.job-info {
  display: flex;
  flex-direction: column;
  gap: 8px;
  padding: 12px 14px;
  border: 1px solid var(--el-border-color-lighter);
  border-radius: 8px;
}

.job-info__grid {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(160px, 1fr));
  gap: 8px;
}

.job-info__field {
  display: flex;
  flex-direction: column;
  gap: 4px;
  color: var(--el-text-color-secondary);
  font-size: 12px;
}

.job-info__field input,
.job-info__field textarea {
  font-size: 13px;
}

.job-info__select {
  height: 32px;
  padding: 0 8px;
  border: 1px solid var(--el-border-color);
  border-radius: 4px;
  background: transparent;
  color: var(--el-text-color-primary);
  font-size: 13px;
}

.job-info__actions {
  display: flex;
  justify-content: flex-end;
}

.add-requirement {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 10px 12px;
  border: 1px dashed var(--el-border-color);
  border-radius: 8px;
}

.add-requirement__select,
.requirement-card__category {
  height: 32px;
  padding: 0 8px;
  border: 1px solid var(--el-border-color);
  border-radius: 4px;
  background: transparent;
  color: var(--el-text-color-primary);
  font-size: 13px;
}

.add-requirement__skill {
  flex: 1;
  min-width: 120px;
}

.add-requirement__level {
  width: 160px;
}

.requirements-grid {
  display: grid;
  grid-template-columns: repeat(6, minmax(0, 1fr));
  gap: 12px;
}

.req-column {
  grid-column: span 2;
  display: flex;
  flex-direction: column;
  gap: 8px;
  padding: 10px;
  border: 1px solid var(--el-border-color-lighter);
  border-radius: 8px;
  background: var(--el-fill-color-blank);
}

.req-column--must,
.req-column--nice {
  grid-column: span 3;
}

.req-column--must {
  border-top: 3px solid var(--el-color-primary);
}

.req-column--nice {
  border-top: 3px solid var(--el-color-warning);
}

.req-column__head {
  display: flex;
  align-items: center;
  justify-content: space-between;
}

.req-column__head h3 {
  margin: 0;
  font-size: 13px;
  font-weight: 600;
}

.req-column__count {
  min-width: 20px;
  padding: 1px 6px;
  border-radius: 10px;
  background: var(--el-fill-color-light);
  color: var(--el-text-color-secondary);
  font-size: 11px;
  text-align: center;
}

.req-column__hint {
  margin: 0;
  color: var(--el-text-color-secondary);
  font-size: 11px;
}

.req-column__empty {
  margin: 0;
  padding: 12px 0;
  color: var(--el-text-color-placeholder);
  font-size: 12px;
  text-align: center;
}

.requirement-card {
  display: flex;
  flex-direction: column;
  gap: 6px;
  padding: 8px 10px;
  border: 1px solid var(--el-border-color-lighter);
  border-radius: 6px;
  background: var(--el-bg-color);
}

.requirement-card__head {
  display: flex;
  align-items: center;
  justify-content: space-between;
}

.requirement-card__field {
  display: flex;
  flex-direction: column;
  gap: 3px;
  color: var(--el-text-color-secondary);
  font-size: 11px;
}

.requirement-card__evidence {
  margin: 0;
  padding: 4px 6px;
  border-left: 2px solid var(--el-border-color);
  color: var(--el-text-color-secondary);
  font-size: 11px;
  line-height: 1.5;
}

.requirement-card__actions {
  display: flex;
  flex-wrap: wrap;
  gap: 4px;
}

.job-detail__tip {
  margin: 0;
  color: var(--el-text-color-secondary);
  font-size: 11px;
}

@media (max-width: 1100px) {
  .requirements-grid {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }

  .req-column,
  .req-column--must,
  .req-column--nice {
    grid-column: span 1;
  }
}
</style>
