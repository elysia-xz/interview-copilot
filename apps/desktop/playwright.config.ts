import { defineConfig } from '@playwright/test'

/**
 * Electron E2E 配置（TASK-042）。
 *
 * 原则：
 * - **串行**（workers=1）：Electron 实例会占用系统凭据/剪贴板等全局资源；
 * - **不重试**（retries=0）：E2E 失败应立刻暴露，重试会掩盖真实不稳定；
 * - 失败时保留截图与 trace 到 `test-results/`（已 gitignore）；
 * - 每个用例使用独立的数据目录（见 fixtures/app.ts），互不污染。
 */
export default defineConfig({
  testDir: './e2e/specs',
  timeout: 90_000,
  expect: { timeout: 15_000 },
  fullyParallel: false,
  workers: 1,
  retries: 0,
  reporter: [['list']],
  outputDir: './test-results',
  use: {
    trace: 'retain-on-failure',
    screenshot: 'only-on-failure',
    video: 'off',
  },
})
