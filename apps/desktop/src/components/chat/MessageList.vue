<script setup lang="ts">
import { computed, nextTick, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { ArrowDown } from '@element-plus/icons-vue'
import type { ChatMessage } from '../../composables/useSseChat'
import {
  afterJumpToBottom,
  isNearBottom,
  nextState,
  preserveScrollTop,
  resetState,
  type AutoScrollState,
} from '../../composables/useAutoScroll'
import MessageItem from './MessageItem.vue'

/**
 * 消息列表（TASK-030 建立；TASK-035 增强滚动与增量加载）。
 *
 * 滚动策略：
 * - 距底部 ≤48 px 时自动跟随（流式输出时视图跟随）；
 * - 用户上滚离开底部 → 停止跟随并显示「回到底部」；
 * - 用户手动滚回底部 → 自动恢复跟随；
 * - 切换会话 → 重置为跟随并滚到底。
 */
const props = defineProps<{
  messages: ChatMessage[]
  loading?: boolean
  /** 是否有更多历史消息（用于显示"加载更多"）。 */
  hasMore?: boolean
  loadingMore?: boolean
}>()

const emit = defineEmits<{
  /** 用户点击「加载更多」。 */
  loadMore: []
}>()

const listRef = ref<HTMLElement | null>(null)
const state = ref<AutoScrollState>(resetState())

const showJump = computed(() => state.value.showJumpToBottom)

function metrics(): { scrollTop: number; scrollHeight: number; clientHeight: number } {
  const element = listRef.value
  if (!element) {
    return { scrollTop: 0, scrollHeight: 0, clientHeight: 0 }
  }
  return {
    scrollTop: element.scrollTop,
    scrollHeight: element.scrollHeight,
    clientHeight: element.clientHeight,
  }
}

/** 滚到底部（仅当处于跟随模式或强制时）。 */
async function scrollToBottom(force = false): Promise<void> {
  if (!force && !state.value.following) {
    return
  }
  await nextTick()
  const element = listRef.value
  if (element) {
    element.scrollTop = element.scrollHeight
  }
}

/** 滚动事件：更新跟随状态。 */
function onScroll(): void {
  const current = metrics()
  const next = nextState(state.value, current)
  if (next.following !== state.value.following || next.showJumpToBottom !== state.value.showJumpToBottom) {
    state.value = next
  }
  // 到顶附近时触发加载更多（由父组件决定是否真的请求）
  if (current.scrollTop <= 24 && props.hasMore && !props.loadingMore) {
    emit('loadMore')
  }
}

/** 「回到底部」按钮。 */
async function jumpToBottom(): Promise<void> {
  state.value = afterJumpToBottom()
  await scrollToBottom(true)
}

/** 记录加载前的滚动位置，供"加载更多"后保持视觉位置。 */
async function captureForLoadMore(): Promise<void> {
  const before = metrics()
  await nextTick()
  const element = listRef.value
  if (element) {
    element.scrollTop = preserveScrollTop(before.scrollHeight, before.scrollTop, element.scrollHeight)
  }
}

// 新消息到达：跟随模式滚到底；否则保持当前位置并显示按钮
watch(
  () => props.messages.length,
  async () => {
    if (state.value.following) {
      await scrollToBottom()
    } else {
      state.value = { following: false, showJumpToBottom: true }
    }
  },
)

// 最后一条消息内容变化（流式增量）：跟随模式持续贴底
watch(
  () => props.messages[props.messages.length - 1]?.content,
  async () => {
    if (state.value.following) {
      await scrollToBottom()
    }
  },
)

onMounted(async () => {
  await scrollToBottom(true)
})

onBeforeUnmount(() => {
  // 组件销毁无需额外清理；定时器均由渲染层管理
})

defineExpose({
  scrollToBottom,
  jumpToBottom,
  captureForLoadMore,
  resetScroll: async () => {
    state.value = resetState()
    await scrollToBottom(true)
  },
  isNearBottom: () => isNearBottom(metrics()),
})
</script>

<template>
  <div class="message-list__wrapper">
    <div ref="listRef" class="message-list" @scroll.passive="onScroll">
      <div v-if="props.loading" class="message-list__loading">加载中…</div>
      <div v-if="props.loadingMore" class="message-list__loading">加载更早的消息…</div>
      <button
        v-else-if="props.hasMore"
        type="button"
        class="message-list__more"
        @click="emit('loadMore')"
      >
        加载更多
      </button>

      <MessageItem v-for="message in props.messages" :key="message.key" :message="message" />
    </div>

    <transition name="fade">
      <button
        v-if="showJump"
        type="button"
        class="message-list__jump"
        title="回到底部"
        @click="jumpToBottom"
      >
        <el-icon><ArrowDown /></el-icon>
        <span>回到底部</span>
      </button>
    </transition>
  </div>
</template>

<style scoped>
.message-list__wrapper {
  position: relative;
  flex: 1;
  min-height: 0;
  display: flex;
  flex-direction: column;
}

.message-list {
  flex: 1;
  overflow-y: auto;
  padding: 16px 20px;
}

.message-list__loading {
  text-align: center;
  color: var(--icp-text-muted);
  font-size: 12px;
  padding: 12px;
}

.message-list__more {
  display: block;
  margin: 0 auto 12px;
  padding: 3px 12px;
  font-size: 12px;
  color: var(--icp-text-muted);
  background: var(--icp-bg-muted);
  border: 1px solid var(--icp-border);
  border-radius: 999px;
  cursor: pointer;
}

.message-list__more:hover {
  color: var(--el-color-primary);
}

.message-list__jump {
  position: absolute;
  right: 20px;
  bottom: 12px;
  display: flex;
  align-items: center;
  gap: 4px;
  padding: 5px 12px;
  font-size: 12px;
  color: var(--el-color-primary);
  background: var(--icp-bg-elevated, #fff);
  border: 1px solid var(--icp-border);
  border-radius: 999px;
  box-shadow: 0 2px 8px rgba(0, 0, 0, 0.12);
  cursor: pointer;
}

.fade-enter-active,
.fade-leave-active {
  transition: opacity 0.15s ease;
}

.fade-enter-from,
.fade-leave-to {
  opacity: 0;
}
</style>
