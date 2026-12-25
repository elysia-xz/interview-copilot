<script setup lang="ts">
import { useRoute, useRouter } from 'vue-router'

import AppTitleBar from '../components/common/AppTitleBar.vue'
import BackendStatusBar from '../components/common/BackendStatusBar.vue'
import OfflineBanner from '../components/common/OfflineBanner.vue'

/** 主窗口布局：自绘标题栏 + 左侧导航 + 内容区。 */
const route = useRoute()
const router = useRouter()

interface NavItem {
  path: string
  label: string
}

const navItems: NavItem[] = [
  { path: '/', label: '问答' },
  { path: '/history', label: '历史' },
  { path: '/profile', label: '个人资料' },
  { path: '/jobs', label: '岗位 JD' },
  { path: '/match', label: '匹配分析' },
  { path: '/interview', label: '模拟面试' },
  { path: '/training-history', label: '训练记录' },
  { path: '/providers', label: '供应商' },
  { path: '/settings', label: '设置' },
  { path: '/about', label: '关于' },
]

function isActive(path: string): boolean {
  return route.path === path
}

function go(path: string): void {
  void router.push(path)
}
</script>

<template>
  <div class="main-layout">
    <AppTitleBar />
    <BackendStatusBar />
    <OfflineBanner />
    <div class="body">
      <nav class="sidebar">
        <button
          v-for="item in navItems"
          :key="item.path"
          class="nav-item"
          :class="{ active: isActive(item.path) }"
          type="button"
          @click="go(item.path)"
        >
          {{ item.label }}
        </button>
      </nav>
      <main class="content">
        <router-view />
      </main>
    </div>
  </div>
</template>

<style scoped>
.main-layout {
  display: flex;
  flex-direction: column;
  height: 100%;
}

.body {
  display: flex;
  flex: 1;
  min-height: 0;
}

.sidebar {
  display: flex;
  flex-direction: column;
  gap: 2px;
  width: 168px;
  padding: 12px 8px;
  background: var(--icp-surface-raised);
  border-right: 1px solid var(--icp-border);
}

.nav-item {
  padding: 9px 12px;
  border: none;
  border-radius: 6px;
  background: transparent;
  color: var(--icp-text-muted);
  text-align: left;
  font-size: 13px;
  cursor: pointer;
}

.nav-item:hover {
  background: rgba(255, 255, 255, 0.05);
  color: var(--icp-text);
}

.nav-item.active {
  background: rgba(59, 130, 246, 0.16);
  color: var(--icp-text);
  font-weight: 600;
}

.content {
  flex: 1;
  min-width: 0;
  overflow: auto;
  padding: 20px 24px;
}
</style>
