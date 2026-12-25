/**
 * 五种回答模式与回答状态的展示元数据（TASK-079 / TASK-080）。
 *
 * 与后端 `evidence/AnswerMode`、`evidence/AnswerStatus` 对齐；
 * 本文件只放前端展示用的文案/配色，不放任何提示词逻辑。
 */

export type AnswerModeValue = 'CONCISE' | 'STANDARD' | 'DEEP' | 'STAR' | 'PRINCIPLE'

export interface AnswerModeOption {
  value: AnswerModeValue
  label: string
  hint: string
}

export const ANSWER_MODE_OPTIONS: AnswerModeOption[] = [
  { value: 'STANDARD', label: '标准', hint: '先给结论，再按要点展开（默认）' },
  { value: 'CONCISE', label: '简洁', hint: '一句话结论 + 少量要点' },
  { value: 'DEEP', label: '深入', hint: '原理、步骤、取舍与追问' },
  { value: 'STAR', label: 'STAR', hint: '按 S/T/A/R 四段组织，仅引用真实经历' },
  { value: 'PRINCIPLE', label: '原理', hint: '只讲通用原理，禁止个人经历陈述' },
]

export function answerModeLabel(value?: string | null): string {
  if (!value) {
    return '标准'
  }
  const option = ANSWER_MODE_OPTIONS.find((item) => item.value === value)
  return option ? option.label : value
}

export interface AnswerStatusMeta {
  label: string
  tone: 'success' | 'warning' | 'danger' | 'info'
  hint: string
}

export const ANSWER_STATUS_META: Record<string, AnswerStatusMeta> = {
  SUPPORTED: {
    label: '有证据支持',
    tone: 'success',
    hint: '个人经历陈述均有可用证据支撑。',
  },
  PARTIALLY_SUPPORTED: {
    label: '部分支持',
    tone: 'warning',
    hint: '部分陈述缺少证据，或包含无法确定性验证的内容。',
  },
  UNSUPPORTED: {
    label: '未通过证据校验',
    tone: 'danger',
    hint: '存在被移除的无依据个人经历陈述，或本次回答未完成校验。',
  },
  GENERAL_KNOWLEDGE: {
    label: '通用知识',
    tone: 'info',
    hint: '本次回答不含个人经历陈述。',
  },
}

export const ANSWER_STATUS_UNKNOWN: AnswerStatusMeta = {
  label: '未校验',
  tone: 'info',
  hint: '该回答没有证据校验状态（例如中途停止）。',
}
