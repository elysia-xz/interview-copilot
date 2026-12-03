import { copyFileSync, existsSync, mkdirSync } from 'node:fs'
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

/**
 * 把主进程用到的静态资源复制到 `out/main`（TASK-058 修复）。
 *
 * 背景：electron-vite 只打包 TS，`electron/main/windows/splash.html` 不会自动出现在
 * 产物里，导致打包版 `loadFile(out/main/splash.html)` 报 `ERR_FILE_NOT_FOUND`。
 * 小文件用内联插件复制即可，不引入额外依赖。
 */
function copyMainAssets(): Plugin {
  const assets = ['splash.html']
  const sourceDir = resolve(__dirname, 'electron/main/windows')
  return {
    name: 'icp-copy-main-assets',
    apply: 'build',
    writeBundle() {
      const outDir = resolve(__dirname, 'out/main')
      mkdirSync(outDir, { recursive: true })
      for (const asset of assets) {
        const from = resolve(sourceDir, asset)
        if (existsSync(from)) {
          copyFileSync(from, resolve(outDir, asset))
        }
      }
    },
  }
}
export default defineConfig({
  main: {
    plugins: [externalizeDepsPlugin(), copyMainAssets()],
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
      // 体积预算（TASK-054）：见 scripts/check-bundle-size.mjs
      chunkSizeWarningLimit: 900,
      rollupOptions: {
        input: { index: resolve(__dirname, 'src/index.html') },
        output: {
          /**
           * 厂商包拆分（TASK-054）。
           *
           * 目的：让"稳定、几乎不变"的第三方库与业务代码分离，命中缓存；
           * 同时把体积最大的 markdown 渲染链（markdown-it + highlight.js + DOMPurify）
           * 单独成块 —— 它只在展示回答时才需要，首屏不必加载。
           *
           * 注意：不追求"块数越多越好"，过多小 chunk 反而增加请求开销（本地 file:// 无网络，
           * 但仍影响解析与 GC），因此只按大依赖分三组。
           */
          manualChunks(id) {
            if (!id.includes('node_modules')) {
              return undefined
            }
            if (
              id.includes('markdown-it') ||
              id.includes('highlight.js') ||
              id.includes('dompurify') ||
              id.includes('linkify-it') ||
              id.includes('mdurl') ||
              id.includes('uc.micro')
            ) {
              return 'vendor-markdown'
            }
            if (id.includes('element-plus') || id.includes('@element-plus')) {
              return 'vendor-element'
            }
            if (id.includes('/vue/') || id.includes('vue-router') || id.includes('pinia') || id.includes('@vue/')) {
              return 'vendor-vue'
            }
            return 'vendor-misc'
          },
        },
      },
    },
  },
})
