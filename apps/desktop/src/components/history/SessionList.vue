<script setup lang="ts">
import type { SessionSummary } from '../../stores/session'
import SessionListItem from './SessionListItem.vue'

/** 历史会话列表容器（TASK-033）。 */
const props = defineProps<{
  sessions: SessionSummary[]
  currentSessionId?: number | null
}>()

const emit = defineEmits<{
  open: [id: number]
  removed: [id: number]
}>()
</script>

<template>
  <ul class="session-list">
    <SessionListItem
      v-for="session in props.sessions"
      :key="session.id"
      :session="session"
      :active="session.id === props.currentSessionId"
      @open="emit('open', $event)"
      @removed="emit('removed', $event)"
    />
  </ul>
</template>

<style scoped>
.session-list {
  margin: 0;
  padding: 0;
  display: flex;
  flex-direction: column;
  gap: 2px;
}
</style>
