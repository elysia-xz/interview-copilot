<script setup lang="ts">
/**
 * TASK-011 占位入口的升级版：展示后端托管状态（STARTING/READY/FAILED/STOPPED），
 * 并在 READY 后通过 API 读取健康信息。TASK-010 会用路由 + 布局替换本组件。
 */
import { onMounted, onUnmounted, ref } from 'vue'

import type { BackendStatus } from '@interview-copilot/shared'

const status = ref<BackendStatus>('STARTING')
const message = ref('正在启动本地服务…')
const apiBase = ref('')
const version = ref('...')
const dataDir = ref('')
const dbStatus = ref('')

let unsubscribe: (() => void) | undefined

const statusText: Record<BackendStatus, string> = {
  STARTING: '启动中',
  READY: '已就绪',
  FAILED: '启动失败',
  STOPPED: '已停止',
}

async function refreshFromBackend(): Promise<void> {
  try {
    const endpoint = await window.icp.backend.getEndpoint()
    status.value = endpoint.status
    apiBase.value = endpoint.apiBase
    message.value = endpoint.message ?? statusText[endpoint.status]

    if (endpoint.status === 'READY' && endpoint.apiBase) {
      const response = await fetch(`${endpoint.apiBase}/health`, {
        headers: { Accept: 'application/json' },
      })
      const body = await response.json()
      dbStatus.value = body?.data?.db ?? 'unknown'
      version.value = body?.data?.version ?? version.value
    }
  } catch (error) {
    message.value = error instanceof Error ? error.message : String(error)
  }
}

onMounted(async () => {
  try {
    const info = await window.icp.app.getInfo()
    version.value = info.version
    dataDir.value = info.dataDir
  } catch {
    version.value = 'unavailable'
  }

  unsubscribe = window.icp.backend.onStatus((payload) => {
    status.value = payload.status
    message.value = payload.message ?? statusText[payload.status]
    if (payload.status === 'READY') {
      void refreshFromBackend()
    }
  })

  await refreshFromBackend()
})

onUnmounted(() => unsubscribe?.())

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
  <div class="app-shell">
    <header class="titlebar">
      <span class="brand">Interview Copilot</span>
      <span class="badge">AI 辅助</span>
      <span class="spacer" />
      <button class="btn" title="最小化" @click="minimize">—</button>
      <button class="btn" title="最大化/还原" @click="toggleMaximize">□</button>
      <button class="btn danger" title="关闭" @click="close">×</button>
    </header>

    <main class="content">
      <h1>工程骨架已就绪</h1>
      <p class="hint">
        Sprint 0 基础架构：Electron 托管 Java 后端 + SQLite/Flyway（页面结构由 TASK-010 交付）。
      </p>

      <div class="status" :data-status="status">
        <span class="dot" />
        <span class="label">本地服务：{{ statusText[status] }}</span>
        <span class="msg">{{ message }}</span>
      </div>

      <dl class="meta">
        <dt>版本</dt>
        <dd>{{ version }}</dd>
        <dt>API</dt>
        <dd class="path">{{ apiBase || '（未就绪）' }}</dd>
        <dt>数据库</dt>
        <dd>{{ dbStatus || '（未知）' }}</dd>
        <dt>数据目录</dt>
        <dd class="path">{{ dataDir || '（未就绪）' }}</dd>
      </dl>
    </main>
  </div>
</template>

<style>
:root {
  color-scheme: dark;
}

html,
body,
#app {
  height: 100%;
  margin: 0;
}

body {
  font-family: 'Segoe UI', 'Microsoft YaHei', system-ui, sans-serif;
  background: #0f1115;
  color: #e6e8ee;
}

.app-shell {
  display: flex;
  flex-direction: column;
  height: 100%;
}

.titlebar {
  display: flex;
  align-items: center;
  gap: 8px;
  height: 40px;
  padding: 0 8px 0 12px;
  background: #161a21;
  border-bottom: 1px solid #232936;
  -webkit-app-region: drag;
  user-select: none;
}

.brand {
  font-weight: 600;
  letter-spacing: 0.2px;
}

.badge {
  font-size: 11px;
  padding: 2px 6px;
  border-radius: 4px;
  background: #2b3a55;
  color: #9fc0ff;
}

.spacer {
  flex: 1;
}

.btn {
  -webkit-app-region: no-drag;
  width: 32px;
  height: 28px;
  border: none;
  border-radius: 4px;
  background: transparent;
  color: #cfd6e4;
  cursor: pointer;
  font-size: 14px;
}

.btn:hover {
  background: #262d3b;
}

.btn.danger:hover {
  background: #8b2f2f;
  color: #fff;
}

.content {
  padding: 32px;
}

h1 {
  font-size: 20px;
  margin: 0 0 8px;
}

.hint {
  color: #8b93a7;
  margin: 0 0 20px;
}

.status {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 10px 14px;
  margin-bottom: 24px;
  border-radius: 6px;
  background: #161a21;
  border: 1px solid #232936;
}

.dot {
  width: 8px;
  height: 8px;
  border-radius: 50%;
  background: #d0a020;
}

.status[data-status='READY'] .dot {
  background: #35c46a;
}

.status[data-status='FAILED'] .dot {
  background: #d64b4b;
}

.label {
  font-weight: 600;
}

.msg {
  color: #8b93a7;
  font-size: 13px;
}

.meta {
  display: grid;
  grid-template-columns: 88px 1fr;
  gap: 8px 16px;
  margin: 0;
}

.meta dt {
  color: #8b93a7;
}

.meta dd {
  margin: 0;
}

.path {
  word-break: break-all;
  color: #b9c3d6;
}
</style>
