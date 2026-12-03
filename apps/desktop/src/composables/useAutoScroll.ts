/**
 * 自动滚动控制器（TASK-035）。
 *
 * 交互约定（基线 §10）：
 * - 内容在**底部阈值**（默认 48 px）内时，新内容到达自动跟随到底；
 * - 用户主动上滚超出阈值 → 停止跟随，并显示「回到底部」按钮；
 * - 点击按钮 → 恢复跟随并滚到底；
 * - 切换会话 → 重置为「跟随」状态。
 *
 * 设计要点：把"滚动位置判断"与"是否跟随"拆成两个独立状态，
 * 这样用户手动滚回底部时能自动恢复跟随（不需要再点按钮）。
 */

import { AUTO_SCROLL_BOTTOM_THRESHOLD_PX } from '@interview-copilot/shared'

// 常量集中在 shared（TASK-053）
export const SCROLL_BOTTOM_THRESHOLD_PX = AUTO_SCROLL_BOTTOM_THRESHOLD_PX

export interface ScrollMetrics {
  scrollTop: number
  scrollHeight: number
  clientHeight: number
}

export interface AutoScrollState {
  /** 是否处于「跟随」模式。 */
  following: boolean
  /** 是否显示「回到底部」按钮。 */
  showJumpToBottom: boolean
}

/** 判断是否已接近底部。 */
export function isNearBottom(metrics: ScrollMetrics, threshold = SCROLL_BOTTOM_THRESHOLD_PX): boolean {
  const distance = metrics.scrollHeight - metrics.scrollTop - metrics.clientHeight
  return distance <= threshold
}

/**
 * 状态机：根据当前滚动位置推导"是否跟随 / 是否显示按钮"。
 *
 * @param current 当前状态
 * @param metrics 最新滚动度量
 */
export function nextState(
  current: AutoScrollState,
  metrics: ScrollMetrics,
  threshold = SCROLL_BOTTOM_THRESHOLD_PX,
): AutoScrollState {
  const nearBottom = isNearBottom(metrics, threshold)
  if (nearBottom) {
    // 用户滚回底部：自动恢复跟随，隐藏按钮
    return { following: true, showJumpToBottom: false }
  }
  if (current.following) {
    // 原本跟随，但用户上滚离开了底部：停止跟随并提示
    return { following: false, showJumpToBottom: true }
  }
  return { following: false, showJumpToBottom: true }
}

/** 点击「回到底部」后的状态。 */
export function afterJumpToBottom(): AutoScrollState {
  return { following: true, showJumpToBottom: false }
}

/** 切换会话时重置。 */
export function resetState(): AutoScrollState {
  return { following: true, showJumpToBottom: false }
}

/**
 * 计算"到顶加载更多"后为保持视觉位置需要的 scrollTop。
 *
 * @param previousScrollHeight 加载前的 scrollHeight
 * @param previousScrollTop    加载前的 scrollTop
 * @param newScrollHeight      加载后的 scrollHeight
 */
export function preserveScrollTop(
  previousScrollHeight: number,
  previousScrollTop: number,
  newScrollHeight: number,
): number {
  const grew = Math.max(0, newScrollHeight - previousScrollHeight)
  return previousScrollTop + grew
}

/** 消息合并：按 seq 去重并保持升序（增量补拉使用）。 */
export function mergeBySeq<T extends { seq: number }>(existing: T[], incoming: T[]): T[] {
  if (incoming.length === 0) {
    return existing
  }
  const bySeq = new Map<number, T>()
  for (const item of existing) {
    bySeq.set(item.seq, item)
  }
  for (const item of incoming) {
    // 后到的覆盖先到的（服务端状态更新优先）
    bySeq.set(item.seq, item)
  }
  return Array.from(bySeq.values()).sort((a, b) => a.seq - b.seq)
}
