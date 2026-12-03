<script setup lang="ts">
import { ArrowRight, Star } from '@element-plus/icons-vue'
import type { SessionSummary } from '../../stores/session'
import SessionActions from './SessionActions.vue'

/**
 * 单条历史会话（TASK-033）：标题、最后活动时间、消息数、置顶/归档标记。
 * 操作按钮（置顶/归档/改名/删除）在 TASK-034 实现，本组件只负责展示与"打开"。
 */
const props = defineProps<{
  session: SessionSummary
  active?: boolean
}>()

const emit = defineEmits<{
  open: [id: number]
  removed: [id: number]
}>()

/** 相对时间：今天显示 HH:mm，昨天显示"昨天"，更早显示 MM-DD。 */
function formatTime(value?: string | null): string {
  if (!value) {
    return '—'
  }
  const date = new Date(value)
  if (Number.isNaN(date.getTime())) {
    return '—'
  }
  const now = new Date()
  const sameDay =
    date.getFullYear() === now.getFullYear() &&
    date.getMonth() === now.getMonth() &&
    date.getDate() === now.getDate()
  if (sameDay) {
    return `${String(date.getHours()).padStart(2, '0')}:${String(date.getMinutes()).padStart(2, '0')}`
  }
  const yesterday = new Date(now)
  yesterday.setDate(now.getDate() - 1)
  const isYesterday =
    date.getFullYear() === yesterday.getFullYear() &&
    date.getMonth() === yesterday.getMonth() &&
    date.getDate() === yesterday.getDate()
  if (isYesterday) {
    return '昨天'
  }
  return `${String(date.getMonth() + 1).padStart(2, '0')}-${String(date.getDate()).padStart(2, '0')}`
}

const activityAt = computed(() => props.session.lastMessageAt ?? props.session.createdAt ?? null)
</script>

<template>
  <li
    class="session-item"
    :class="{ 'session-item--active': props.active }"
    :data-session-id="props.session.id"
    @click="emit('open', props.session.id)"
  >
    <div class="session-item__main">
      <div class="session-item__title">
        <el-icon v-if="props.session.pinned" class="session-item__pin"><Star /></el-icon>
        <span class="session-item__text">{{ props.session.title }}</span>
        <el-tag v-if="props.session.archived" size="small" type="info">已归档</el-tag>
      </div>
      <div class="session-item__meta">
        <span>{{ formatTime(activityAt) }}</span>
        <span>{{ props.session.messageCount ?? 0 }} 条消息</span>
        <span v-if="props.session.scene !== 'QA'" class="session-item__scene">
          {{ props.session.scene }}
        </span>
      </div>
    </div>
    <SessionActions :session="props.session" @removed="emit('removed', $event)" />
    <el-icon class="session-item__arrow"><ArrowRight /></el-icon>
  </li>
</template>

<style scoped>
.session-item {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 10px 12px;
  border-radius: 8px;
  cursor: pointer;
  list-style: none;
  transition: background 0.15s ease;
}

.session-item:hover {
  background: var(--icp-bg-muted);
}

.session-item--active {
  background: var(--el-color-primary-light-9);
}

.session-item__main {
  flex: 1;
  min-width: 0;
}

.session-item__title {
  display: flex;
  align-items: center;
  gap: 6px;
  font-size: 13px;
  color: var(--icp-text);
}

.session-item__text {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.session-item__pin {
  color: var(--el-color-warning);
  font-size: 13px;
}

.session-item__meta {
  margin-top: 3px;
  display: flex;
  gap: 10px;
  font-size: 11px;
  color: var(--icp-text-muted);
}

.session-item__arrow {
  color: var(--icp-text-muted);
  font-size: 12px;
}
</style>
