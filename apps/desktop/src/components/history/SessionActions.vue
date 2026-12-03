<script setup lang="ts">
import { ArrowDown, ArrowUp, Delete, Edit, FolderRemove, FolderAdd } from '@element-plus/icons-vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import type { SessionSummary } from '../../stores/session'
import { TITLE_MAX_LENGTH, useSessionStore } from '../../stores/session'
import { ApiError } from '../../services/http'

/**
 * 会话操作（TASK-034）：置顶 / 归档 / 改名 / 清空 / 删除。
 *
 * 破坏性操作（清空、删除）**必须二次确认**，并写明影响范围（不可恢复）。
 */
const props = defineProps<{
  session: SessionSummary
}>()

const emit = defineEmits<{
  /** 会话被删除（父组件据此刷新列表/跳转）。 */
  removed: [id: number]
}>()

const sessionStore = useSessionStore()
const busy = ref(false)

function toastError(error: unknown): void {
  if (error instanceof ApiError) {
    const hint =
      error.code === 'COMMON_NOT_FOUND'
        ? '会话不存在或已被删除'
        : error.code === 'COMMON_CONFLICT'
          ? '数据已被其他操作修改，请刷新后重试'
          : error.message
    ElMessage.error(`${error.code}：${hint}`)
    return
  }
  ElMessage.error(error instanceof Error ? error.message : '操作失败')
}

async function withBusy(action: () => Promise<void>): Promise<void> {
  if (busy.value) {
    return
  }
  busy.value = true
  try {
    await action()
  } catch (error) {
    toastError(error)
  } finally {
    busy.value = false
  }
}

/** 置顶 / 取消置顶。 */
async function onTogglePin(): Promise<void> {
  await withBusy(async () => {
    await sessionStore.setPinned(props.session.id, !props.session.pinned)
    ElMessage.success(props.session.pinned ? '已取消置顶' : '已置顶')
  })
}

/** 归档 / 取消归档。 */
async function onToggleArchive(): Promise<void> {
  await withBusy(async () => {
    await sessionStore.setArchived(props.session.id, !props.session.archived)
    ElMessage.success(props.session.archived ? '已取消归档' : '已归档')
  })
}

/** 改名：ElMessageBox.prompt + 非空/长度校验。 */
async function onRename(): Promise<void> {
  let value: string
  try {
    const result = await ElMessageBox.prompt('请输入新的会话标题', '重命名会话', {
      confirmButtonText: '保存',
      cancelButtonText: '取消',
      inputValue: props.session.title,
      inputValidator: (input: string) => {
        const trimmed = (input ?? '').trim()
        if (!trimmed) {
          return '标题不能为空'
        }
        if (trimmed.length > TITLE_MAX_LENGTH) {
          return `标题不能超过 ${TITLE_MAX_LENGTH} 个字符`
        }
        return true
      },
    })
    value = String(result.value ?? '').trim()
  } catch {
    // 用户取消：不产生请求
    return
  }

  await withBusy(async () => {
    await sessionStore.renameSession(props.session.id, value)
    ElMessage.success('已重命名')
  })
}

/** 清空消息：二次确认。 */
async function onClear(): Promise<void> {
  try {
    await ElMessageBox.confirm(
      `将清空「${props.session.title}」的 ${props.session.messageCount ?? 0} 条消息，此操作不可恢复。`,
      '清空消息',
      { type: 'warning', confirmButtonText: '清空', cancelButtonText: '取消' },
    )
  } catch {
    return
  }

  await withBusy(async () => {
    const deleted = await sessionStore.clearMessages(props.session.id)
    ElMessage.success(`已清空 ${deleted} 条消息`)
  })
}

/** 删除会话：二次确认（级联删除消息）。 */
async function onDelete(): Promise<void> {
  try {
    await ElMessageBox.confirm(
      `将删除「${props.session.title}」及其全部消息，此操作不可恢复。`,
      '删除会话',
      { type: 'error', confirmButtonText: '删除', cancelButtonText: '取消' },
    )
  } catch {
    return
  }

  await withBusy(async () => {
    const id = props.session.id
    await sessionStore.deleteSession(id)
    ElMessage.success('会话已删除')
    emit('removed', id)
  })
}
</script>

<template>
  <el-dropdown trigger="click" :disabled="busy" @click.stop>
    <el-button link size="small" class="session-actions__trigger" @click.stop>···</el-button>
    <template #dropdown>
      <el-dropdown-menu>
        <el-dropdown-item @click.stop="onTogglePin">
          <el-icon><component :is="props.session.pinned ? ArrowDown : ArrowUp" /></el-icon>
          {{ props.session.pinned ? '取消置顶' : '置顶' }}
        </el-dropdown-item>
        <el-dropdown-item @click.stop="onToggleArchive">
          <el-icon><component :is="props.session.archived ? FolderAdd : FolderRemove" /></el-icon>
          {{ props.session.archived ? '取消归档' : '归档' }}
        </el-dropdown-item>
        <el-dropdown-item @click.stop="onRename">
          <el-icon><Edit /></el-icon>
          重命名
        </el-dropdown-item>
        <el-dropdown-item divided @click.stop="onClear">
          <el-icon><Delete /></el-icon>
          清空消息
        </el-dropdown-item>
        <el-dropdown-item @click.stop="onDelete">
          <el-icon><Delete /></el-icon>
          删除会话
        </el-dropdown-item>
      </el-dropdown-menu>
    </template>
  </el-dropdown>
</template>

<style scoped>
.session-actions__trigger {
  padding: 0 6px;
  color: var(--icp-text-muted);
}
</style>
