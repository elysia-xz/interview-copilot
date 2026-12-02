import { resolve } from 'node:path'

import { defineConfig } from 'vitest/config'

/**
 * 桌面端单测配置（TASK-009 起提供基础能力；TASK-040 负责覆盖率门禁与完整用例）。
 *
 * 与 electron.vite.config.ts 保持一致：`@interview-copilot/shared` 直接指向源码，
 * 不做独立构建产物。
 */
export default defineConfig({
  resolve: {
    alias: {
      '@interview-copilot/shared': resolve(__dirname, '../../packages/shared/src/index.ts'),
    },
  },
  test: {
    environment: 'node',
    include: ['test/**/*.test.ts'],
    reporters: 'default',
  },
})
