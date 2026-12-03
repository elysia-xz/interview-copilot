<script setup lang="ts">
import { onMounted, ref } from 'vue'

import { APP_VERSION, type AppInfo } from '@interview-copilot/shared'

/**
 * 关于页（TASK-050）。
 *
 * 内容：产品与版本、运行时版本、平台、数据/日志目录、授权与产品红线声明。
 * **不展示**任何"隐藏/反监考"类能力说明（产品红线 R-01–R-06）。
 */
const appVersion = ref(APP_VERSION)
const dataDir = ref('')
const logDir = ref('')
const electronVersion = ref('unknown')
const chromeVersion = ref('unknown')
const nodeVersion = ref('unknown')
const platform = ref('win32')

/** 产品红线摘要（固定文案，避免被误改）。 */
const RED_LINES: Array<{ id: string; text: string }> = [
  { id: 'R-01', text: '不实现隐蔽作弊、规避监考、绕过面试或考试规则的能力。' },
  { id: 'R-02', text: '不提供屏幕录制、OCR 截屏、键鼠注入等能力。' },
  { id: 'R-03', text: '不伪装窗口、不隐藏进程、不规避任何检测。' },
  { id: 'R-04', text: '不做"不被发现"类宣传或功能。' },
  { id: 'R-05', text: '不使用你的数据训练模型，不上传对话到本项目服务器。' },
  { id: 'R-06', text: 'API Key 仅存于本机凭据存储，界面与数据库均不保存明文。' },
]

onMounted(async () => {
  try {
    const info: AppInfo | undefined = await window.icp?.app?.getInfo?.()
    if (!info) {
      return
    }
    appVersion.value = info.version
    dataDir.value = info.dataDir
    logDir.value = info.logDir ?? `${info.dataDir}\\logs`
    platform.value = info.platform
    electronVersion.value =
      info.versions?.electron ?? navigator.userAgent.match(/Electron\/([\d.]+)/)?.[1] ?? 'unknown'
    chromeVersion.value = info.versions?.chrome ?? 'unknown'
    nodeVersion.value = info.versions?.node ?? 'unknown'
  } catch {
    // 关于页不因 IPC 失败而崩溃
  }
})
</script>

<template>
  <section class="about-page">
    <header class="page-header">
      <h2>关于</h2>
      <span class="hint">本地优先、透明合规的 AI 面试辅助工具</span>
    </header>

    <div class="card">
      <h3 class="card__title">版本与环境</h3>
      <dl>
        <dt>产品</dt>
        <dd>Interview Copilot</dd>
        <dt>版本</dt>
        <dd>{{ appVersion }}</dd>
        <dt>平台</dt>
        <dd>{{ platform }}（Windows 10/11 桌面）</dd>
        <dt>Electron</dt>
        <dd>{{ electronVersion }}</dd>
        <dt>Chromium</dt>
        <dd>{{ chromeVersion }}</dd>
        <dt>Node</dt>
        <dd>{{ nodeVersion }}</dd>
      </dl>
    </div>

    <div class="card">
      <h3 class="card__title">数据与日志</h3>
      <dl>
        <dt>数据目录</dt>
        <dd class="path">{{ dataDir || '（主进程信息不可用）' }}</dd>
        <dt>日志目录</dt>
        <dd class="path">{{ logDir || '（主进程信息不可用）' }}</dd>
        <dt>数据库</dt>
        <dd class="path">{{ dataDir ? `${dataDir}\\data\\interview-copilot.db` : '—' }}</dd>
      </dl>
      <p class="card__note">
        卸载应用默认**不会**删除上述目录；如需彻底清理，请手动删除。日志默认不记录提示词与回答内容。
      </p>
    </div>

    <div class="card">
      <h3 class="card__title">授权与使用边界</h3>
      <p class="card__paragraph">
        使用本工具前，请确认你已获得面试方/考试方的明确授权，并遵守其规则。
        本工具仅提供"提示与参考"能力，是否使用、何时使用由你自行判断并承担相应责任。
      </p>
      <ul class="red-lines">
        <li v-for="item in RED_LINES" :key="item.id">
          <span class="red-lines__id">{{ item.id }}</span>
          <span>{{ item.text }}</span>
        </li>
      </ul>
    </div>

    <div class="card">
      <h3 class="card__title">开源许可</h3>
      <p class="card__paragraph">
        本项目使用 Electron、Vue、Element Plus、Tailwind CSS、Spring Boot、SQLite 等开源组件，
        其许可信息随安装包 `resources/licenses.txt` 提供（第三方许可见各自仓库）。
      </p>
    </div>
  </section>
</template>

<style scoped>
.about-page {
  display: flex;
  flex-direction: column;
  gap: 12px;
  padding-bottom: 24px;
}

.page-header {
  display: flex;
  align-items: baseline;
  gap: 12px;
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
  padding: 14px 16px;
}

.card__title {
  margin: 0 0 10px;
  font-size: 13px;
  font-weight: 600;
}

dl {
  display: grid;
  grid-template-columns: 96px 1fr;
  gap: 6px 16px;
  margin: 0;
}

dt {
  color: var(--icp-text-muted);
  font-size: 12px;
}

dd {
  font-size: 12px;
  word-break: break-all;
  margin: 0;
}

.path {
  font-family: ui-monospace, SFMono-Regular, Consolas, monospace;
}

.card__note,
.card__paragraph {
  font-size: 12px;
  color: var(--icp-text-muted);
  line-height: 1.7;
  margin: 8px 0 0;
}

.red-lines {
  list-style: none;
  margin: 8px 0 0;
  padding: 0;
  display: flex;
  flex-direction: column;
  gap: 6px;
}

.red-lines li {
  display: flex;
  gap: 8px;
  font-size: 12px;
  line-height: 1.6;
}

.red-lines__id {
  flex: 0 0 auto;
  font-family: ui-monospace, SFMono-Regular, Consolas, monospace;
  color: var(--icp-text-muted);
}
</style>
