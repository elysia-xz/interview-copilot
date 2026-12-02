<script setup lang="ts">
import { onMounted, ref } from 'vue'

import { APP_VERSION } from '@interview-copilot/shared'

/** 关于页（TASK-010 占位；版本/数据目录/日志入口在 TASK-050 完善）。 */
const appVersion = ref(APP_VERSION)
const dataDir = ref('')
const electronVersion = ref('')

onMounted(async () => {
  try {
    const info = await window.icp.app.getInfo()
    appVersion.value = info.version
    dataDir.value = info.dataDir
    electronVersion.value = navigator.userAgent.match(/Electron\/([\d.]+)/)?.[1] ?? 'unknown'
  } catch {
    /* 忽略：关于页不应因 IPC 失败而报错 */
  }
})
</script>

<template>
  <section>
    <header class="page-header">
      <h2>关于</h2>
      <span class="hint">本地优先、透明合规的 AI 面试辅助工具</span>
    </header>

    <div class="card">
      <dl>
        <dt>产品</dt>
        <dd>Interview Copilot</dd>
        <dt>版本</dt>
        <dd>{{ appVersion }}</dd>
        <dt>Electron</dt>
        <dd>{{ electronVersion }}</dd>
        <dt>数据目录</dt>
        <dd class="path">{{ dataDir || '（未就绪）' }}</dd>
      </dl>
      <p class="notice">
        使用前请确认已获得面试方/考试方的明确授权。本应用不提供隐藏使用、规避监考或欺骗考官的能力。
      </p>
    </div>
  </section>
</template>

<style scoped>
.page-header {
  display: flex;
  align-items: baseline;
  gap: 12px;
  margin-bottom: 16px;
}

h2 {
  font-size: 16px;
}

.hint {
  font-size: 12px;
  color: var(--icp-text-muted);
}

.card {
  border: 1px solid var(--icp-border);
  border-radius: 8px;
  background: var(--icp-surface-raised);
  padding: 16px;
}

dl {
  display: grid;
  grid-template-columns: 96px 1fr;
  gap: 8px 16px;
}

dt {
  color: var(--icp-text-muted);
  font-size: 13px;
}

dd {
  font-size: 13px;
  word-break: break-all;
}

.notice {
  margin-top: 16px;
  padding-top: 12px;
  border-top: 1px solid var(--icp-border);
  font-size: 12px;
  color: var(--icp-text-muted);
}
</style>
