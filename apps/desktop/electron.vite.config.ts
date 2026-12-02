import { resolve } from 'node:path'

import vue from '@vitejs/plugin-vue'
import { defineConfig, externalizeDepsPlugin } from 'electron-vite'
import type { Plugin } from 'vite'

import { CSP_PRODUCTION } from './electron/main/security/csp-policy'

/**
 * `packages/shared` 的解析别名。
 *
 * 设计决策（TASK-009）：shared 是**纯源码 TS 包**，由 electron-vite 直接打包进
 * main/preload/renderer，不做独立构建产物。因此：
 *  - 不能把 `@interview-copilot/shared` 声明为 desktop 的 runtime 依赖
 *    （externalizeDepsPlugin 会把它外部化，运行时解析到 .ts 源码而失败）；
 *  - 统一通过本别名指向 `packages/shared/src/index.ts`。
 * 若后续 shared 体积增长或需被 Node 直接 require，再改为构建 dist 产物。
 */
const sharedAlias = {
  '@interview-copilot/shared': resolve(__dirname, '../../packages/shared/src/index.ts'),
}

/**
 * 生产构建时把 CSP 写入 index.html 的 <meta>。
 *
 * 与运行时 `onHeadersReceived` 形成双保险：file:// 场景下 webRequest 不一定触发，
 * 但 <meta> CSP 一定生效。开发模式不注入，避免阻断 Vite HMR 的 ws 连接。
 */
function injectProductionCsp(): Plugin {
  return {
    name: 'icp-inject-csp',
    apply: 'build',
    transformIndexHtml(html) {
      const meta = `<meta http-equiv="Content-Security-Policy" content="${CSP_PRODUCTION}" />`
      // 必须放在 <head> 起始位置：meta CSP 只对之后的资源生效
      return html.replace('<head>', `<head>\n    ${meta}`)
    },
  }
}

export default defineConfig({
  main: {
    plugins: [externalizeDepsPlugin()],
    resolve: { alias: sharedAlias },
    build: {
      rollupOptions: {
        input: { index: resolve(__dirname, 'electron/main/index.ts') },
      },
    },
  },
  preload: {
    plugins: [externalizeDepsPlugin()],
    resolve: { alias: sharedAlias },
    build: {
      rollupOptions: {
        input: { index: resolve(__dirname, 'electron/preload/index.ts') },
      },
    },
  },
  renderer: {
    root: resolve(__dirname, 'src'),
    resolve: {
      alias: {
        ...sharedAlias,
        '@renderer': resolve(__dirname, 'src'),
        '@shared': resolve(__dirname, '../../packages/shared/src'),
      },
    },
    plugins: [vue(), injectProductionCsp()],
    build: {
      rollupOptions: {
        input: { index: resolve(__dirname, 'src/index.html') },
      },
    },
  },
})
