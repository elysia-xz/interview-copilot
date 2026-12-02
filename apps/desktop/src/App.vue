<script setup lang="ts">
/**
 * TASK-009 占位入口：验证主窗口可显示、无边框可拖动、preload 契约可调用。
 * TASK-010 会用路由 + 布局替换本组件。
 */
import { onMounted, ref } from 'vue'

const version = ref('...')
const dataDir = ref('')

onMounted(async () => {
  try {
    const info = await window.icp.app.getInfo()
    version.value = info.version
    dataDir.value = info.dataDir
  } catch {
    version.value = 'unavailable'
  }
})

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
        TASK-009：Electron + Vue 3 + TypeScript 基础骨架（页面结构由 TASK-010 交付）。
      </p>
      <dl class="meta">
        <dt>版本</dt>
        <dd>{{ version }}</dd>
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
  margin: 0 0 24px;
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
