<script setup lang="ts">
import { computed } from 'vue'
import type { ChatMessage } from '../../composables/useSseChat'
import {
  ANSWER_STATUS_META,
  ANSWER_STATUS_UNKNOWN,
  answerModeLabel,
} from '../../services/answer-mode'
import { FACT_CATEGORY_LABELS, FACT_STATUS_META } from '../../services/profile-api'

/**
 * 证据面板（TASK-080，ADR-022 / D6）。
 *
 * 展示本次回答的：回答状态徽标、被引用的个人事实（含原文出处/确认状态）、
 * 资料缺口、可能的追问、逐条核查结果，以及「本次发送内容」查看（仅发送相关事实与岗位要求）。
 * 纯文本渲染（插值），不使用 v-html；V0.1 消息没有这些字段时组件不渲染。
 */
const props = defineProps<{
  message: ChatMessage
}>()

const visible = computed(
  () =>
    props.message.role === 'assistant' &&
    (Boolean(props.message.answerStatus) ||
      Boolean(props.message.sendScope) ||
      Boolean(props.message.evidence?.length) ||
      Boolean(props.message.gaps?.length) ||
      Boolean(props.message.degraded)),
)

const statusMeta = computed(
  () =>
    ANSWER_STATUS_META[props.message.answerStatus ?? ''] ?? ANSWER_STATUS_UNKNOWN,
)

const evidence = computed(() => props.message.evidence ?? [])
const gaps = computed(() => props.message.gaps ?? [])
const followUps = computed(() => props.message.followUps ?? [])
const claims = computed(() => props.message.claims ?? [])
const sendScope = computed(() => props.message.sendScope)

const scopeModeLabel = computed(() => answerModeLabel(sendScope.value?.answerMode))

function categoryLabel(category?: string | null): string {
  if (!category) {
    return '未分类'
  }
  return FACT_CATEGORY_LABELS[category] ?? category
}

function confirmLabel(status?: string | null): string {
  if (!status) {
    return '未知状态'
  }
  return FACT_STATUS_META[status]?.label ?? status
}

function claimSupportLabel(support?: string | null): string {
  switch (support) {
    case 'SUPPORTED':
      return '已支持'
    case 'PARTIAL':
      return '部分支持'
    case 'UNSUPPORTED':
      return '未通过'
    case 'GENERAL':
      return '通用知识'
    default:
      return support ?? '未知'
  }
}

function coverageText(): string {
  const coverage = sendScope.value?.coverage
  if (!coverage) {
    return ''
  }
  const returned = Number(coverage.returnedCount ?? 0)
  const candidate = Number(coverage.candidateCount ?? 0)
  const requirements = Number(coverage.jobRequirementCount ?? 0)
  const hasEvidence = coverage.hasEvidence ? '有' : '无'
  return `可用事实 ${returned}/${candidate} 条；岗位要求 ${requirements} 条；是否存在证据：${hasEvidence}`
}
</script>

<template>
  <section v-if="visible" class="answer-evidence" data-testid="answer-evidence">
    <div class="answer-evidence__status">
      <span
        class="answer-status"
        :class="`answer-status--${statusMeta.tone}`"
        data-testid="answer-status"
      >
        {{ statusMeta.label }}
      </span>
      <span class="answer-evidence__hint">{{ statusMeta.hint }}</span>
      <span v-if="props.message.degraded" class="answer-evidence__degraded" data-testid="answer-degraded">
        已降级为纯文本（未通过证据校验）
      </span>
    </div>

    <div v-if="evidence.length > 0" class="answer-evidence__block" data-testid="evidence-list">
      <h4>证据（仅发送与问题相关的事实，不含简历全文）</h4>
      <ul class="evidence-list">
        <li
          v-for="item in evidence"
          :key="item.factId"
          class="evidence-item"
          :data-fact-id="item.factId"
        >
          <div class="evidence-item__head">
            <span class="evidence-item__id">#{{ item.factId }}</span>
            <span v-if="item.projectName" class="evidence-item__project">{{ item.projectName }}</span>
            <span class="evidence-item__used" :class="{ 'evidence-item__used--on': item.used }">
              {{ item.used ? '已引用' : '未引用' }}
            </span>
            <span class="evidence-item__meta">
              {{ categoryLabel(item.category) }} · {{ confirmLabel(item.confirmStatus) }}
            </span>
          </div>
          <p class="evidence-item__content">{{ item.content }}</p>
          <p v-if="item.excerpt" class="evidence-item__excerpt">原文：{{ item.excerpt }}</p>
        </li>
      </ul>
    </div>
    <p v-else class="answer-evidence__empty">本次未检索到与问题相关的个人事实证据。</p>

    <div v-if="gaps.length > 0" class="answer-evidence__block" data-testid="answer-gaps">
      <h4>资料缺口</h4>
      <ul class="evidence-list">
        <li v-for="(gap, index) in gaps" :key="index" class="gap-item">{{ gap }}</li>
      </ul>
    </div>

    <div v-if="followUps.length > 0" class="answer-evidence__block" data-testid="answer-followups">
      <h4>可能的追问</h4>
      <ul class="evidence-list">
        <li v-for="(item, index) in followUps" :key="index" class="followup-item">{{ item }}</li>
      </ul>
    </div>

    <details v-if="claims.length > 0" class="answer-evidence__claims" data-testid="answer-claims">
      <summary>逐条核查（{{ claims.length }}）</summary>
      <ul class="evidence-list">
        <li v-for="(claim, index) in claims" :key="index" class="claim-item">
          <span class="claim-item__support" :class="`claim-item__support--${claim.support ?? 'UNKNOWN'}`">
            {{ claimSupportLabel(claim.support) }}
          </span>
          <span class="claim-item__kind">{{ claim.kind === 'PROJECT' ? '个人经历' : '通用知识' }}</span>
          <span v-if="claim.factId != null" class="claim-item__fact">#{{ claim.factId }}</span>
          <span class="claim-item__text">{{ claim.text }}</span>
          <span v-if="claim.reason" class="claim-item__reason">{{ claim.reason }}</span>
        </li>
      </ul>
    </details>

    <details v-if="sendScope" class="send-scope" data-testid="send-scope">
      <summary>
        本次发送内容（{{ sendScope.facts?.length ?? 0 }} 条事实 /
        {{ sendScope.jobRequirements?.length ?? 0 }} 条岗位要求）
      </summary>
      <p class="send-scope__mode">回答模式：{{ scopeModeLabel }}</p>
      <p class="send-scope__hint">仅发送以下内容与通用知识指令，不发送整份简历或 JD 原文。</p>

      <h5>个人事实</h5>
      <ul v-if="sendScope.facts && sendScope.facts.length > 0" class="evidence-list">
        <li v-for="fact in sendScope.facts" :key="fact.factId" class="scope-fact">
          #{{ fact.factId }} {{ fact.content }}
          <span v-if="fact.excerpt" class="scope-fact__excerpt">（出处：{{ fact.excerpt }}）</span>
        </li>
      </ul>
      <p v-else class="answer-evidence__empty">无</p>

      <h5>岗位要求</h5>
      <ul
        v-if="sendScope.jobRequirements && sendScope.jobRequirements.length > 0"
        class="evidence-list"
      >
        <li
          v-for="requirement in sendScope.jobRequirements"
          :key="requirement.requirementId"
          class="scope-requirement"
        >
          [{{ requirement.category }}] {{ requirement.skill }}
          <span v-if="requirement.level">（{{ requirement.level }}）</span>
        </li>
      </ul>
      <p v-else class="answer-evidence__empty">无</p>

      <p v-if="coverageText()" class="send-scope__coverage">{{ coverageText() }}</p>
      <p v-if="sendScope.generalKnowledgeInstruction" class="send-scope__general">
        通用知识指令：{{ sendScope.generalKnowledgeInstruction }}
      </p>
    </details>
  </section>
</template>

<style scoped>
.answer-evidence {
  margin-top: 10px;
  padding-top: 8px;
  border-top: 1px dashed var(--icp-border, #dcdfe6);
  font-size: 12px;
  line-height: 1.6;
}

.answer-evidence__status {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 8px;
  margin-bottom: 6px;
}

.answer-status {
  display: inline-block;
  padding: 1px 8px;
  border-radius: 999px;
  font-size: 11px;
  font-weight: 600;
}

.answer-status--success {
  background: var(--el-color-success-light-9, #f0f9eb);
  color: var(--el-color-success, #67c23a);
}

.answer-status--warning {
  background: var(--el-color-warning-light-9, #fdf6ec);
  color: var(--el-color-warning, #e6a23c);
}

.answer-status--danger {
  background: var(--el-color-danger-light-9, #fef0f0);
  color: var(--el-color-danger, #f56c6c);
}

.answer-status--info {
  background: var(--el-color-info-light-9, #f4f4f5);
  color: var(--el-color-info, #909399);
}

.answer-evidence__hint {
  color: var(--icp-text-muted, #909399);
}

.answer-evidence__degraded {
  color: var(--el-color-danger, #f56c6c);
  font-weight: 600;
}

.answer-evidence__block {
  margin-bottom: 6px;
}

.answer-evidence__block h4 {
  margin: 4px 0;
  font-size: 12px;
  font-weight: 600;
}

.answer-evidence__empty {
  margin: 4px 0;
  color: var(--icp-text-muted, #909399);
}

.evidence-list {
  margin: 0;
  padding-left: 0;
  list-style: none;
}

.evidence-item {
  margin: 4px 0;
  padding: 6px 8px;
  background: var(--icp-bg-subtle, #f5f7fa);
  border-radius: 6px;
}

.evidence-item__head {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 6px;
  color: var(--icp-text-muted, #909399);
}

.evidence-item__id {
  font-weight: 600;
}

.evidence-item__used {
  padding: 0 6px;
  border-radius: 999px;
  background: var(--icp-bg-muted, #eef0f3);
}

.evidence-item__used--on {
  background: var(--el-color-success-light-9, #f0f9eb);
  color: var(--el-color-success, #67c23a);
}

.evidence-item__content {
  margin: 2px 0;
  color: var(--icp-text, #303133);
}

.evidence-item__excerpt {
  margin: 2px 0 0;
  color: var(--icp-text-muted, #909399);
}

.gap-item,
.followup-item {
  margin: 3px 0;
}

.answer-evidence__claims,
.send-scope {
  margin-top: 6px;
}

.answer-evidence__claims summary,
.send-scope summary {
  cursor: pointer;
  color: var(--icp-text-muted, #909399);
}

.claim-item {
  margin: 3px 0;
  display: flex;
  flex-wrap: wrap;
  gap: 4px;
}

.claim-item__support {
  font-weight: 600;
}

.claim-item__support--SUPPORTED {
  color: var(--el-color-success, #67c23a);
}

.claim-item__support--PARTIAL {
  color: var(--el-color-warning, #e6a23c);
}

.claim-item__support--UNSUPPORTED {
  color: var(--el-color-danger, #f56c6c);
}

.claim-item__reason {
  color: var(--icp-text-muted, #909399);
}

.send-scope h5 {
  margin: 6px 0 2px;
  font-size: 12px;
}

.send-scope p {
  margin: 3px 0;
}

.scope-fact__excerpt {
  color: var(--icp-text-muted, #909399);
}
</style>
