<script setup lang="ts">
import { useUiStore } from '../../stores/ui'

/**
 * 自绘标题栏（TASK-010 基础版；TASK-052 打磨）。
 *
 * 产品名与"AI 辅助"标识常显且不可隐藏（产品红线）。
 */
const ui = useUiStore()

async function minimize(): Promise<void> {
  await window.icp.window.minimize()
}

async function toggleMaximize(): Promise<void> {
  await window.icp.window.maximize()
}

async function close(): Promise<void> {
  await window.icp.window.close()
}
</script>

<template>
  <header class="titlebar icp-drag">
    <span class="brand">Interview Copilot</span>
    <span class="badge">AI 辅助</span>
    <span class="status" :data-status="ui.backendStatus">
      <span class="dot" />
      {{ ui.isBackendReady ? '服务就绪' : ui.backendMessage }}
    </span>
    <span class="spacer" />
    <el-button text class="win-btn icp-no-drag" title="最小化" @click="minimize">—</el-button>
    <el-button text class="win-btn icp-no-drag" title="最大化/还原" @click="toggleMaximize">
      □
    </el-button>
    <el-button text class="win-btn danger icp-no-drag" title="关闭" @click="close">×</el-button>
  </header>
</template>

<style scoped>
.titlebar {
  display: flex;
  align-items: center;
  gap: 8px;
  height: 40px;
  padding: 0 6px 0 12px;
  background: var(--icp-surface-raised);
  border-bottom: 1px solid var(--icp-border);
  user-select: none;
}

.brand {
  font-weight: 600;
}

.badge {
  font-size: 11px;
  padding: 2px 6px;
  border-radius: 4px;
  background: #2b3a55;
  color: #9fc0ff;
}

.status {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  font-size: 12px;
  color: var(--icp-text-muted);
  margin-left: 8px;
}

.dot {
  width: 6px;
  height: 6px;
  border-radius: 50%;
  background: #d0a020;
}

.status[data-status='READY'] .dot {
  background: #35c46a;
}

.status[data-status='FAILED'] .dot {
  background: var(--icp-danger);
}

.spacer {
  flex: 1;
}

.win-btn {
  width: 32px;
  height: 28px;
  padding: 0;
  color: var(--icp-text);
}

.win-btn.danger:hover {
  background: #8b2f2f;
  color: #fff;
}
</style>
