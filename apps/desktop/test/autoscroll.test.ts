import { describe, expect, it } from 'vitest'
import {
  SCROLL_BOTTOM_THRESHOLD_PX,
  afterJumpToBottom,
  isNearBottom,
  mergeBySeq,
  nextState,
  preserveScrollTop,
  resetState,
} from '../src/composables/useAutoScroll'

function metrics(scrollTop: number, scrollHeight = 1000, clientHeight = 400) {
  return { scrollTop, scrollHeight, clientHeight }
}

describe('UT-SCROLL-001 底部判定', () => {
  it('恰好贴底时判定为接近底部', () => {
    // scrollHeight - scrollTop - clientHeight = 0
    expect(isNearBottom(metrics(600))).toBe(true)
  })

  it('阈值内判定为接近底部', () => {
    expect(isNearBottom(metrics(600 - SCROLL_BOTTOM_THRESHOLD_PX))).toBe(true)
  })

  it('超出阈值判定为离开底部', () => {
    expect(isNearBottom(metrics(600 - SCROLL_BOTTOM_THRESHOLD_PX - 1))).toBe(false)
  })

  it('内容不足一屏时视为贴底', () => {
    expect(isNearBottom({ scrollTop: 0, scrollHeight: 200, clientHeight: 400 })).toBe(true)
  })
})

describe('UT-SCROLL-002 跟随状态机', () => {
  it('初始为跟随且不显示按钮', () => {
    expect(resetState()).toEqual({ following: true, showJumpToBottom: false })
  })

  it('跟随中仍在底部：保持跟随', () => {
    const next = nextState(resetState(), metrics(600))
    expect(next).toEqual({ following: true, showJumpToBottom: false })
  })

  it('跟随中上滚离开底部：停止跟随并显示按钮', () => {
    const next = nextState(resetState(), metrics(200))
    expect(next).toEqual({ following: false, showJumpToBottom: true })
  })

  it('已停止跟随时继续上滚：仍显示按钮', () => {
    const stopped = { following: false, showJumpToBottom: true }
    expect(nextState(stopped, metrics(100))).toEqual({ following: false, showJumpToBottom: true })
  })

  it('用户手动滚回底部：自动恢复跟随并隐藏按钮', () => {
    const stopped = { following: false, showJumpToBottom: true }
    expect(nextState(stopped, metrics(600))).toEqual({ following: true, showJumpToBottom: false })
  })

  it('点击回到底部后恢复跟随', () => {
    expect(afterJumpToBottom()).toEqual({ following: true, showJumpToBottom: false })
  })

  it('切换会话重置为跟随', () => {
    const stopped = { following: false, showJumpToBottom: true }
    expect(nextState(stopped, metrics(100)).following).toBe(false)
    expect(resetState()).toEqual({ following: true, showJumpToBottom: false })
  })
})

describe('UT-SCROLL-003 加载更多保持视觉位置', () => {
  it('新增高度差会补偿到 scrollTop', () => {
    // 头部插入 400px 内容，scrollTop 需同步 +400 才能保持视觉位置不变
    expect(preserveScrollTop(1000, 200, 1400)).toBe(600)
  })

  it('高度未变化时 scrollTop 不变', () => {
    expect(preserveScrollTop(1000, 200, 1000)).toBe(200)
  })

  it('高度变小时不退化为负补偿', () => {
    expect(preserveScrollTop(1000, 200, 900)).toBe(200)
  })
})

describe('UT-SCROLL-004 增量合并', () => {
  const msg = (seq: number, content = `m${seq}`) => ({ seq, content })

  it('空增量返回原数组', () => {
    const existing = [msg(1)]
    expect(mergeBySeq(existing, [])).toBe(existing)
  })

  it('按 seq 升序合并', () => {
    const merged = mergeBySeq([msg(1), msg(3)], [msg(2)])
    expect(merged.map((m) => m.seq)).toEqual([1, 2, 3])
  })

  it('重复 seq 不产生重复消息', () => {
    const merged = mergeBySeq([msg(1), msg(2)], [msg(2), msg(3)])
    expect(merged).toHaveLength(3)
    expect(merged.map((m) => m.seq)).toEqual([1, 2, 3])
  })

  it('后到的同 seq 覆盖先到的（状态更新优先）', () => {
    const merged = mergeBySeq([msg(2, '旧内容')], [msg(2, '新内容')])
    expect(merged[0].content).toBe('新内容')
  })

  it('乱序输入仍输出升序', () => {
    const merged = mergeBySeq([], [msg(3), msg(1), msg(2)])
    expect(merged.map((m) => m.seq)).toEqual([1, 2, 3])
  })

  it('不丢消息（并集）', () => {
    const merged = mergeBySeq([msg(1), msg(2)], [msg(3), msg(4)])
    expect(merged.map((m) => m.seq)).toEqual([1, 2, 3, 4])
  })
})
