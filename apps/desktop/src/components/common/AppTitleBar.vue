<script setup lang="ts">
import { onBeforeUnmount, onMounted, ref } from 'vue'
import { voiceIndicatorVisible } from '../../composables/useVoiceIndicator'

/**
 * 自绘标题栏（TASK-052 打磨）。
 *
 * - 拖拽区：整条标题栏 `icp-drag`，按钮 `icp-no-drag`；
 * - 三个窗口按钮；最大化状态**由主进程事件驱动**（不靠轮询，避免状态错位）；
 * - 产品名与「AI 辅助」标识常显，**没有任何设置项可隐藏**（产品红线）。
 */
const maximized = ref(false)
let unsubscribe: (() => void) | undefined

onMounted(async () => {
  try {
    const state = await window.icp?.window?.isMaximized?.()
    maximized.value = Boolean(state?.maximized)
  } catch {
    // 主进程不可用时保持默认
  }
  unsubscribe = window.icp?.window?.onWindowMaximized?.((payload) => {
    maximized.value = Boolean(payload?.maximized)
  })
})

onBeforeUnmount(() => {
  unsubscribe?.()
  unsubscribe = undefined
})

async function minimize(): Promise<void> {
  await window.icp?.window?.minimize?.()
}

async function toggleMaximize(): Promise<void> {
  await window.icp?.window?.maximize?.()
}

async function close(): Promise<void> {
  await window.icp?.window?.close?.()
}

/** 双击标题栏切换最大化（Windows 习惯）。 */
async function onDoubleClick(): Promise<void> {
  await toggleMaximize()
}
</script>

<template>
  <header class="titlebar icp-drag" @dblclick="onDoubleClick">
    <span class="titlebar__brand">Interview Copilot</span>
    <span class="titlebar__badge">AI 辅助</span>
    <!-- TASK-086：录音期间在标题栏同时显示可见指示，不可隐藏 -->
    <span v-if="voiceIndicatorVisible" class="titlebar__recording" data-testid="titlebar-recording">
      正在录音
    </span>
    <span class="titlebar__spacer" />

    <el-button
      text
      class="titlebar__btn icp-no-drag"
      :title="'最小化'"
      aria-label="最小化"
      @click="minimize"
    >
      &#x2013;
    </el-button>
    <el-button
      text
      class="titlebar__btn icp-no-drag"
      :title="maximized ? '还原' : '最大化'"
      :aria-label="maximized ? '还原' : '最大化'"
      :data-maximized="String(maximized)"
      @click="toggleMaximize"
    >
      <span v-if="maximized" class="titlebar__icon">&#x2750;</span>
      <span v-else class="titlebar__icon">&#x25A1;</span>
    </el-button>
    <el-button
      text
      class="titlebar__btn titlebar__btn--danger icp-no-drag"
      title="关闭"
      aria-label="关闭"
      @click="close"
    >
      &#x2715;
    </el-button>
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
  flex: 0 0 auto;
}

.titlebar__brand {
  font-weight: 600;
}

.titlebar__badge {
  font-size: 11px;
  padding: 2px 6px;
  border-radius: 4px;
  background: #2b3a55;
  color: #9fc0ff;
}

.titlebar__spacer {
  flex: 1;
}

.titlebar__recording {
  font-size: 11px;
  padding: 2px 6px;
  border-radius: 4px;
  background: #5b1f1f;
  color: #ffb4b4;
  font-weight: 600;
}

.titlebar__btn {
  width: 34px;
  height: 28px;
  padding: 0;
  color: var(--icp-text);
  font-size: 12px;
}

.titlebar__icon {
  font-size: 11px;
  line-height: 1;
}

.titlebar__btn--danger:hover {
  background: #8b2f2f;
  color: #fff;
}
</style>
