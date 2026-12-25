<script setup lang="ts">
/**
 * 历史训练记录与并列对比（TASK-090；附带 TASK-088/089 的评价与报告展示）。
 *
 * 只展示后端已保存的数据；对比仅并列两份报告，不计算分数差值、不绘制进步曲线。
 */
import { computed, onMounted, ref } from 'vue'
import { ElMessage } from 'element-plus'

import ErrorNotice from '../components/common/ErrorNotice.vue'
import { useErrorHandler } from '../composables/useErrorHandler'
import {
  compareTraining,
  evaluateInterview,
  getTrainingReport,
  listTrainingHistory,
  type TrainingComparison,
  type TrainingHistoryItem,
  type TrainingReport,
} from '../services/interview-api'

const { banner, present, clear, canRetry } = useErrorHandler()
const loading = ref(true)
const busy = ref<string | null>(null)
const items = ref<TrainingHistoryItem[]>([])
const leftId = ref<number | ''>('')
const rightId = ref<number | ''>('')
const comparison = ref<TrainingComparison | null>(null)
const report = ref<TrainingReport | null>(null)

const roleLabel = (role: string): string =>
  role === 'INTERVIEWER' ? '我（面试官）' : '我（候选人）'
const canCompare = computed(
  () => leftId.value !== '' && rightId.value !== '' && busy.value == null,
)

async function load(): Promise<void> {
  loading.value = true
  clear()
  try {
    items.value = await listTrainingHistory()
    const evaluated = items.value.filter((item) => item.hasReport)
    leftId.value = evaluated[1]?.interviewId ?? evaluated[0]?.interviewId ?? ''
    rightId.value = evaluated[0]?.interviewId ?? ''
  } catch (error) {
    present(error, 'banner')
  } finally {
    loading.value = false
  }
}

async function runEvaluate(id: number): Promise<void> {
  busy.value = `eval-${id}`
  clear()
  try {
    const result = await evaluateInterview(id)
    ElMessage.success(result.refused ? '无依据，已拒评' : '已生成证据化评价')
    await load()
    report.value = await getTrainingReport(id)
  } catch (error) {
    present(error, 'banner')
  } finally {
    busy.value = null
  }
}

async function openReport(id: number): Promise<void> {
  busy.value = `report-${id}`
  clear()
  try {
    report.value = await getTrainingReport(id)
  } catch (error) {
    present(error, 'banner')
  } finally {
    busy.value = null
  }
}

async function runCompare(): Promise<void> {
  if (!canCompare.value) {
    return
  }
  busy.value = 'compare'
  clear()
  report.value = null
  try {
    comparison.value = await compareTraining(Number(leftId.value), Number(rightId.value))
  } catch (error) {
    comparison.value = null
    present(error, 'banner')
  } finally {
    busy.value = null
  }
}

onMounted(load)
</script>

<template>
  <section class="training-page">
    <header>
      <h1>训练记录</h1>
      <p class="training-page__hint">
        历史训练按开始时间倒序；可生成评价、查看单场报告，或将两次训练并列对比。
        对比只并列展示各自已保存的数据，<strong>不计算分数差值、不绘制进步曲线</strong>。
      </p>
    </header>
    <ErrorNotice v-if="banner" :error="banner" :show-retry="canRetry" @retry="load" @close="clear" />
    <p v-if="loading" data-testid="training-loading">正在加载…</p>
    <template v-else>
      <div v-if="items.length === 0" class="training-empty" data-testid="training-empty">
        还没有训练记录。请先在「模拟面试」完成一场面试。
      </div>
      <table v-else class="training-table">
        <thead>
          <tr>
            <th>训练</th>
            <th>我的角色</th>
            <th>状态</th>
            <th>已评价轮次</th>
            <th>操作</th>
          </tr>
        </thead>
        <tbody>
          <tr
            v-for="item in items"
            :key="item.interviewId"
            data-testid="training-row"
            :data-interview-id="item.interviewId"
          >
            <td>{{ item.title || '模拟面试' }} <span class="training-id">#{{ item.interviewId }}</span></td>
            <td>{{ roleLabel(item.userRole) }}</td>
            <td>{{ item.status === 'FINISHED' ? '已结束' : '进行中' }}</td>
            <td>{{ item.evaluatedTurns }}</td>
            <td class="training-actions">
              <button
                type="button"
                class="training-btn"
                data-testid="training-evaluate"
                :disabled="busy != null"
                @click="runEvaluate(item.interviewId)"
              >
                生成评价
              </button>
              <button
                type="button"
                class="training-btn"
                data-testid="training-open-report"
                :disabled="busy != null || !item.hasReport"
                @click="openReport(item.interviewId)"
              >
                查看报告
              </button>
            </td>
          </tr>
        </tbody>
      </table>

      <div class="training-compare-bar">
        <label>
          训练 A
          <select v-model="leftId" data-testid="training-left-select">
            <option value="" disabled>请选择</option>
            <option
              v-for="item in items"
              :key="item.interviewId"
              :value="item.interviewId"
            >
              {{ item.title || '模拟面试' }} #{{ item.interviewId }}（{{ roleLabel(item.userRole) }}）
            </option>
          </select>
        </label>
        <label>
          训练 B
          <select v-model="rightId" data-testid="training-right-select">
            <option value="" disabled>请选择</option>
            <option
              v-for="item in items"
              :key="item.interviewId"
              :value="item.interviewId"
            >
              {{ item.title || '模拟面试' }} #{{ item.interviewId }}（{{ roleLabel(item.userRole) }}）
            </option>
          </select>
        </label>
        <button
          type="button"
          class="training-btn training-btn--primary"
          data-testid="training-compare"
          :disabled="!canCompare"
          @click="runCompare"
        >
          并列对比
        </button>
      </div>

      <section v-if="comparison" class="training-compare" data-testid="training-comparison">
        <p class="training-page__hint">{{ comparison.notice }}</p>
        <div class="training-compare__grid">
          <article
            v-for="side in ['left', 'right'] as const"
            :key="side"
            class="training-column"
            :data-testid="`training-${side}`"
          >
            <h2>
              {{ side === 'left' ? '训练 A' : '训练 B' }}：{{ comparison[side].title || '模拟面试' }}
              #{{ comparison[side].interviewId }}
            </h2>
            <p>我的角色：{{ roleLabel(comparison[side].userRole) }} · 已评价 {{ comparison[side].evaluatedTurns }} 轮</p>
            <p v-if="comparison[side].empty" class="training-empty">
              {{ comparison[side].notice }}
            </p>
            <template v-else>
              <h3>盲区（{{ comparison[side].blindSpots.length }}）</h3>
              <ul>
                <li v-for="(spot, i) in comparison[side].blindSpots" :key="i">
                  {{ spot.topic }}（{{ spot.score }}/5）：{{ spot.reason }}
                  <blockquote v-if="spot.evidence">{{ spot.evidence }}</blockquote>
                </li>
              </ul>
              <h3>缺口（{{ comparison[side].gaps.length }}）</h3>
              <ul>
                <li v-for="(gap, i) in comparison[side].gaps" :key="i">{{ gap.topic }}：{{ gap.reason }}</li>
              </ul>
              <h3>建议</h3>
              <ol>
                <li v-for="suggestion in comparison[side].suggestions" :key="suggestion.order">
                  {{ suggestion.topic }}：{{ suggestion.action }}
                </li>
              </ol>
              <h3>下一轮主题</h3>
              <ol>
                <li v-for="topic in comparison[side].nextRound" :key="topic.order">{{ topic.topic }}</li>
              </ol>
            </template>
          </article>
        </div>
      </section>

      <section v-if="report" class="training-report" data-testid="training-report">
        <h2>训练报告：{{ report.title || '模拟面试' }} #{{ report.interviewId }}</h2>
        <p v-if="report.empty" class="training-empty">{{ report.notice }}</p>
        <template v-else>
          <p class="training-page__hint">{{ report.notice }}</p>
          <div v-for="turn in report.evaluations" :key="turn.turnNo" class="training-turn">
            <h3>第 {{ turn.turnNo }} 轮</h3>
            <ul>
              <li v-for="dimension in turn.dimensions" :key="dimension.dimension">
                {{ dimension.label }}：{{ dimension.score != null ? `${dimension.score}/5` : '不评分' }}
                — {{ dimension.rationale }}
                <blockquote v-if="dimension.quote">{{ dimension.quote }}</blockquote>
              </li>
            </ul>
          </div>
          <h3>盲区</h3>
          <ul>
            <li v-for="(spot, i) in report.blindSpots" :key="i">
              {{ spot.topic }}（{{ spot.score }}/5）：{{ spot.reason }}
              <blockquote v-if="spot.evidence">{{ spot.evidence }}</blockquote>
            </li>
          </ul>
          <h3>建议</h3>
          <ol>
            <li v-for="suggestion in report.suggestions" :key="suggestion.order">
              {{ suggestion.topic }}：{{ suggestion.action }}（{{ suggestion.reason }}）
            </li>
          </ol>
          <h3>下一轮主题</h3>
          <ol>
            <li v-for="topic in report.nextRound" :key="topic.order">{{ topic.topic }} — {{ topic.reason }}</li>
          </ol>
        </template>
      </section>
    </template>
  </section>
</template>

<style scoped>
.training-page {
  display: flex;
  flex-direction: column;
  gap: 10px;
  height: 100%;
  min-height: 0;
  padding: 16px 20px;
  overflow-y: auto;
  box-sizing: border-box;
}
.training-page h1 { font-size: 18px; margin: 0 0 4px; }
.training-page__hint { margin: 0; color: var(--icp-text-muted, #909399); font-size: 12px; line-height: 1.6; }
.training-empty { color: var(--icp-text-muted, #909399); font-size: 12px; }
.training-table { width: 100%; border-collapse: collapse; font-size: 12px; }
.training-table th, .training-table td { padding: 6px 8px; border-bottom: 1px solid var(--icp-border, #dcdfe6); text-align: left; }
.training-id { color: var(--icp-text-muted, #909399); }
.training-actions { display: flex; gap: 6px; }
.training-btn { padding: 4px 10px; font-size: 12px; border: 1px solid var(--icp-border, #dcdfe6); border-radius: 6px; background: var(--icp-bg, #fff); cursor: pointer; }
.training-btn:disabled { opacity: 0.55; cursor: not-allowed; }
.training-btn--primary { border-color: var(--el-color-primary, #409eff); background: var(--el-color-primary, #409eff); color: #fff; }
.training-compare-bar { display: flex; flex-wrap: wrap; align-items: center; gap: 10px; font-size: 12px; }
.training-compare-bar select { margin-left: 4px; padding: 4px 6px; font-size: 12px; }
.training-compare__grid { display: grid; grid-template-columns: 1fr 1fr; gap: 12px; }
.training-column { padding: 10px; border: 1px solid var(--icp-border, #dcdfe6); border-radius: 8px; font-size: 12px; line-height: 1.6; }
.training-column h2 { font-size: 14px; margin: 0 0 4px; }
.training-column h3 { font-size: 13px; margin: 8px 0 2px; }
.training-column ul, .training-column ol { margin: 0; padding-left: 18px; }
blockquote { margin: 2px 0 4px; padding-left: 8px; border-left: 2px solid var(--icp-border, #dcdfe6); color: var(--icp-text-muted, #909399); }
.training-report { padding: 10px; border: 1px solid var(--icp-border, #dcdfe6); border-radius: 8px; font-size: 12px; line-height: 1.6; }
.training-report h2 { font-size: 14px; margin: 0 0 6px; }
.training-report h3 { font-size: 13px; margin: 8px 0 2px; }
.training-report ul, .training-report ol { margin: 0; padding-left: 18px; }
</style>
