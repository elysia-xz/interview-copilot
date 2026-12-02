import { resolve } from 'node:path'

import vue from '@vitejs/plugin-vue'
import { defineConfig, externalizeDepsPlugin } from 'electron-vite'
import AutoImport from 'unplugin-auto-import/vite'
import Components from 'unplugin-vue-components/vite'
import { ElementPlusResolver } from 'unplugin-vue-components/resolvers'
import type { Plugin } from 'vite'

import { CSP_PRODUCTION } from './electron/main/security/csp-policy'

/**
 * `packages/shared` 的解析别名。
 *
 * 设计决策（TASK-009）：shared 是**纯源码 TS 包**，由 electron-vite 直接打包进
 * main/preload/renderer，不做独立构建产物；因此不声明为 desktop 的 runtime 依赖
 * （否则 externalizeDepsPlugin 会把它外部化，运行时解析到 .ts 源码而失败）。
 */
const sharedAlias = {
  '@interview-copilot/shared': resolve(__dirname, '../../packages/shared/src/index.ts'),
}

/**
 * 生产构建时把 CSP 写入 index.html 的 <meta>（与运行时 onHeadersReceived 双保险）。
 * 开发模式不注入，避免阻断 Vite HMR。
 */
function injectProductionCsp(): Plugin {
  return {
    name: 'icp-inject-csp',
    apply: 'build',
    transformIndexHtml(html) {
      const meta = `<meta http-equiv="Content-Security-Policy" content="${CSP_PRODUCTION}" />`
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
    css: {
      // renderer root 为 src/，显式指向 workspace 根下的 PostCSS 配置
      postcss: resolve(__dirname, 'postcss.config.cjs'),
    },
    plugins: [
      vue(),
      AutoImport({
        imports: ['vue', 'vue-router', 'pinia'],
        resolvers: [ElementPlusResolver()],
        dts: resolve(__dirname, 'src/types/auto-imports.d.ts'),
      }),
      Components({
        resolvers: [ElementPlusResolver()],
        dirs: [resolve(__dirname, 'src/components')],
        dts: resolve(__dirname, 'src/types/components.d.ts'),
      }),
      injectProductionCsp(),
    ],
    build: {
      rollupOptions: {
        input: { index: resolve(__dirname, 'src/index.html') },
      },
    },
  },
})
