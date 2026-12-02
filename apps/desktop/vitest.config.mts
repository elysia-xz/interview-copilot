import { resolve } from 'node:path'

import vue from '@vitejs/plugin-vue'
import { defineConfig } from 'vitest/config'

/**
 * 桌面端单测配置（TASK-010 起启用 jsdom，支持组件与路由测试）。
 *
 * 与 electron.vite.config.ts 保持一致：`@interview-copilot/shared` 直接指向源码，
 * 不做独立构建产物；需注册 @vitejs/plugin-vue 以处理路由懒加载的 .vue 文件。
 */
export default defineConfig({
  plugins: [vue()],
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
  },
})
