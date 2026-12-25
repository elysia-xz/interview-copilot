import { resolve } from 'node:path'

import vue from '@vitejs/plugin-vue'
import AutoImport from 'unplugin-auto-import/vite'
import { defineConfig } from 'vitest/config'

/**
 * 桌面端单测配置（TASK-010 起启用 jsdom，支持组件与路由测试）。
 *
 * 与 electron.vite.config.ts 保持一致：`@interview-copilot/shared` 直接指向源码，
 * 不做独立构建产物；需注册 @vitejs/plugin-vue 以处理路由懒加载的 .vue 文件。
 */
export default defineConfig({
  plugins: [
    vue(),
    // 组件依赖 unplugin-auto-import 注入的 ref/computed/vue-router API；
    // 测试环境若不启用该插件会报 "ref is not defined"（TASK-040）。
    // 注意：**不启用** Components + ElementPlusResolver —— 它会 import element-plus 的 .css，
    // Node 环境无法加载（Unknown file extension ".css"），组件在测试中用桩替代。
    AutoImport({ imports: ['vue', 'vue-router', 'pinia'], dts: false }),
  ],
  resolve: {
    alias: {
      '@interview-copilot/shared': resolve(__dirname, '../../packages/shared/src/index.ts'),
      '@renderer': resolve(__dirname, 'src'),
    },
  },
  test: {
    environment: 'jsdom',
    include: ['test/**/*.test.ts'],
    reporters: 'default',
    // D-123：Windows + Node 24 下 jsdom 偶发 0xC0000005（access violation）导致 worker 崩溃，
    // 表现为 "Worker exited unexpectedly"。改用 forks 池（独立子进程）并限制并发，
    // 牺牲约 1–2 s 换取确定性；连续多轮全绿是收口前提。
    // D-145：Vitest 5 已移除 test.poolOptions，原配置实际未生效（会按文件生成 37 个 worker，
    // 启动高峰把动态 import 页面测试推过超时）；改为顶层 maxWorkers/minWorkers。
    pool: 'forks',
    maxWorkers: 2,
    minWorkers: 1,
    // 5 s 默认值在慢速 Windows 下会让动态 import 的页面测试误超时；
    // 上调到 30 s，仍能捕获真正的挂起。
    testTimeout: 30000,
    coverage: {
      provider: 'v8',
      reporter: ['text-summary', 'text', 'html', 'json-summary'],
      reportsDirectory: './coverage',
      include: ['src/**/*.{ts,vue}'],
      exclude: [
        'src/main.ts',
        'src/types/**',
        'src/**/*.d.ts',
        'src/App.vue',
        // 页面编排层（views/layouts）是"接线 + 布局"，没有可独立验证的算法逻辑，
        // 由 TASK-042 的 Electron E2E 覆盖；单元覆盖率门槛针对逻辑模块
        // （services / stores / composables / components）。
        'src/views/**',
        'src/layouts/**',
      ],
      // 门槛来源：docs/TEST-PLAN.md G-02（行 ≥70%，分支 ≥60%）
      // functions/statements 取同等保守值 60%，避免用未定义的指标误伤
      thresholds: {
        lines: 70,
        branches: 60,
        functions: 60,
        statements: 60,
      },
    },
  },
})
