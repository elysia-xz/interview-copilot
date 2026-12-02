<script setup lang="ts">
import { useSettingsStore } from '../stores/settings'
import { useUiStore } from '../stores/ui'

/** 设置页（TASK-010 占位；完整设置项读写在 TASK-037/050）。 */
const ui = useUiStore()
const settings = useSettingsStore()

function onThemeChange(value: 'system' | 'light' | 'dark'): void {
  ui.setTheme(value)
  settings.set('app.theme', value)
}
</script>

<template>
  <section>
    <header class="page-header">
      <h2>设置</h2>
      <span class="hint">本地优先，配置保存在本机</span>
    </header>

    <div class="card">
      <div class="row">
        <div class="label">
          <strong>主题</strong>
          <p>默认跟随系统；可手动切换浅色 / 深色。</p>
        </div>
        <el-select :model-value="ui.theme" style="width: 140px" @update:model-value="onThemeChange">
          <el-option label="跟随系统" value="system" />
          <el-option label="浅色" value="light" />
          <el-option label="深色" value="dark" />
        </el-select>
      </div>

      <div class="row">
        <div class="label">
          <strong>本地服务</strong>
          <p>{{ ui.backendMessage }}</p>
        </div>
        <el-button :disabled="!ui.isBackendReady">重新检测（待接入）</el-button>
      </div>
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
  padding: 4px 16px;
}

.row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
  padding: 14px 0;
  border-bottom: 1px solid var(--icp-border);
}

.row:last-child {
  border-bottom: none;
}

.label strong {
  font-size: 13px;
}

.label p {
  margin-top: 2px;
  font-size: 12px;
  color: var(--icp-text-muted);
}
</style>
