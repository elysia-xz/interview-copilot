# ELECTRON.md — Interview Copilot 桌面壳层设计

> **V0.2 增量（2026-12-26）**：本文主体仍描述 V0.1 契约（已冻结的 V0.1 基线/交付文档）；V0.2 新增的数据表、API、错误码、权限与隐私变化见 [V0.2-IMPLEMENTATION.md](./V0.2-IMPLEMENTATION.md) 与 ADR-021～026。


| 项目 | 内容 |
|---|---|
| 文档版本 | v0.1.0 |
| 日期 | 2026-11-30 |
| 状态 | 待评审（随基线冻结） |
| 事实来源 | `docs/_design-baseline.md`（v0.1.0 基线，唯一事实来源） |
| 关联文档 | ARCHITECTURE.md、SECURITY.md、API.md、AI-INTEGRATION.md、DEVELOPMENT.md、DEPLOYMENT.md |
| 适用代码 | `apps/desktop`（Electron 45.5.0 / electron-vite 6.0.0 / Vue 3.5.46 / TypeScript 5.9.3） |
| 适用范围 | Windows 11 x64；V0.1 不支持 macOS / Linux |

> 本文是 Interview Copilot 桌面壳层（Electron 主进程、preload、渲染层宿主）的设计文档。
> 启动/退出流程、端口、令牌、环境变量、IPC 通道、窗口规格、路由、快捷键、目录结构、electron-builder 配置**逐字对齐基线 §4、§5、§11**；与基线冲突时以基线为准。
> 基线未覆盖、但实现必须明确的细节，用引用块 `> 设计补充：` 标注，供评审确认后回填基线或登记 ADR。
> 本文只描述设计，不声称任何代码、测试或打包产物已经完成；凡涉及实测的内容均标注"待验证"。

---

## 1. 范围与术语

### 1.1 本文覆盖

1. Electron 进程模型（main / preload / renderer / utility）与安全基调；
2. `apps/desktop` 目录结构与各文件职责；
3. 启动时序（单实例锁 → 数据目录 → 端口 → 令牌 → Java → 健康检查 → 主窗口 → 快捷键 → 托盘）；
4. Java 子进程的路径、注入、日志、健康检查、崩溃恢复、退出与残留验证；
5. 退出时序与单实例二次启动行为；
6. IPC 契约（通道表、`window.icp` 类型、校验约定、事件订阅规范）；
7. 主窗口与悬浮窗的规格与行为、多显示器/DPI、`window-state.json`；
8. 产品红线的工程落地；
9. 全局快捷键、系统托盘；
10. 安全配置（webPreferences、导航拦截、外链、CSP）；
11. 开发/生产差异、electron-builder 打包、错误提示矩阵、调试技巧。

### 1.2 本文不覆盖

- Java 服务内部实现（模块/接口/迁移）：见 ARCHITECTURE.md、API.md、DATABASE.md；
- 渲染层的页面交互细节与组件设计：见 ARCHITECTURE.md、DEVELOPMENT.md；
- 安装/卸载/升级的完整交付流程：见 DEPLOYMENT.md；
- 威胁模型与凭据生命周期：见 SECURITY.md。

### 1.3 术语

| 术语 | 含义 |
|---|---|
| 主进程（main） | Electron 的 Node.js 进程，负责生命周期、窗口、快捷键、托盘、Java 子进程、IPC handler |
| preload | 在渲染进程沙箱中先行执行的脚本，唯一职责是经 `contextBridge` 暴露白名单 API |
| 渲染进程（renderer） | 承载 Vue 3 应用的 Chromium 进程，承载主窗口与悬浮窗两个页面实例 |
| 后端 / Java 服务 | Spring Boot 单体，监听 `127.0.0.1`，提供 `/api/v1/**` 与 SSE |
| 数据目录 | `app.setPath('userData', …)` 指定的目录，生产 `%APPDATA%\InterviewCopilot`，开发 `%APPDATA%\InterviewCopilot-dev` |
| `window.icp` | preload 暴露给渲染进程的唯一桥接对象，契约见 §7 |
| 启动画面 | 后端未就绪时显示的本地静态窗口，不加载任何远程内容 |
| 产品红线 | 基线 §0 的永久性禁止项，工程上不可实现（如 `setContentProtection`） |

---

## 2. Electron 进程模型与安全基调

### 2.1 进程职责总览

| 进程 | 技术栈 | 职责 | 生命周期 |
|---|---|---|---|
| main | Node.js（Electron 45.5.0 内置 Node 24） | 单实例锁、数据目录、端口选择、令牌生成、spawn Java、健康检查、崩溃恢复、窗口管理、全局快捷键、系统托盘、IPC handler 注册、主进程日志、退出编排 | 与 `app` 同生命周期（单实例，仅一个） |
| preload | 受限沙箱脚本 | 通过 `contextBridge.exposeInMainWorld('icp', …)` 暴露 §7 白名单方法；不承载业务逻辑 | 每个渲染进程加载一次 |
| renderer（主窗口） | Vue 3 + TS + Pinia + Element Plus | 问答、历史、供应商、设置、关于（hash 路由 `/`、`/history`、`/providers`、`/settings`、`/about`） | 主窗口 `BrowserWindow` |
| renderer（悬浮窗） | 复用同一渲染层构建产物，加载 `#/floating` | 悬浮辅助：快速提问、展示最近回答、置顶/透明度交互 | 悬浮窗 `BrowserWindow` |
| utility | Electron `utilityProcess` | V0.1 **不启用**（见 §2.2） | — |
| Java 服务 | 独立子进程（`child_process.spawn`） | 本地 API / SSE / SQLite / 凭据管理 | 由主进程托管，随主进程退出 |

进程拓扑关系（与基线 §4 一致）：

```text
┌──────────────────────── Electron 主进程 (Node) ────────────────────────┐
│ 单实例锁 / 端口选择 / 32B 令牌 / 窗口管理 / 全局快捷键 / 系统托盘      │
│ 启动子进程: java.exe -jar app.jar  (env: ICP_DATA_DIR/ICP_PORT/...)    │
└───────┬──────────────────────────────────────────────┬─────────────────┘
        │ spawn / health 轮询 / 优雅关闭               │ IPC（contextBridge）
┌───────▼───────────────────────┐              ┌───────▼──────────────────┐
│ Java 21 Spring Boot (127.0.0.1)│◄── HTTP/SSE ─┤ 渲染进程 Vue 3 (sandbox) │
│ MyBatis + SQLite + Flyway      │              │ 主窗口 / 悬浮窗          │
│ Credential Manager (JNA)       │              └──────────────────────────┘
│ AI 适配器 → 外部供应商 HTTPS   │
└────────────────────────────────┘
```

通信路径只有两条，禁止新增第三条：

1. **主进程 ↔ Java**：HTTP（`GET /api/v1/health`、`POST /api/v1/admin/shutdown`、`PUT /api/v1/settings` 等）+ 环境变量注入；主进程不直连数据库，不解析 Java 内部状态。
2. **主进程 ↔ 渲染进程**：仅经 `ipcMain.handle` / `ipcRenderer.invoke` 与单向事件 `webContents.send`；通道名固定为 §7 表，禁止渲染进程直接访问网络以外的 Node 能力。

> 设计补充：渲染进程访问 Java 走的是 `window.icp.backend.getEndpoint()` 拿到 `apiBase` 与 `token` 后由 `src/services/http.ts` 直连 `http://127.0.0.1:<port>`，而不是经主进程代理。原因：SSE 需要 POST + 自定义头 + `AbortController`，经 IPC 转发会引入流式背压与取消语义的额外复杂度；令牌只注入到渲染进程内存，不进入 URL、不进入日志。

### 2.2 utility 进程的定位（V0.1 不启用）

Electron 的 `utilityProcess` 用于把 CPU 密集或不可信计算放进独立 Chromium 沙箱进程。本项目 V0.1：

- **不创建 `utilityProcess`**：OCR、截屏、知识库等能力属于基线 §0 的禁止项或 V0.2+ 规划，V0.1 没有需要放进 utility 的负载；
- **Java 服务不是 utility 进程**：它是 `child_process.spawn` 产生的独立原生进程，拥有自己的 JRE 与内存，主进程仅通过环境变量、HTTP 与信号管理它；
- **可演进点**：若未来需要本地文件解析（如 V0.3 笔试训练的材料导入），优先评估 `utilityProcess` 而不是在渲染进程做 CPU 密集任务，以避免阻塞 UI 线程。

> 设计补充：在 V0.1 的进程模型评审中，应明确"不新增 utilityProcess"是范围决策而非能力缺失；进程数量固定为 1 个主进程 + 2 个 renderer + 1 个 Java 进程（另有 Electron 自身的 GPU/网络等辅助进程由框架管理）。

### 2.3 安全基调

窗口安全参数以基线 §9.4 为下限，两个窗口统一使用同一份 `webPreferences`：

| 参数 | 值 | 说明 |
|---|---|---|
| `contextIsolation` | `true` | 渲染层 JS 与 preload 的 JS 上下文隔离 |
| `nodeIntegration` | `false` | 渲染层无 `require` / `process` / `Buffer` |
| `sandbox` | `true` | 渲染进程运行在 Chromium OS 级沙箱 |
| `webviewTag` | `false` | 禁止 `<webview>` 嵌入任意页面 |
| `webSecurity` | `true` | 不关闭同源策略 |
| `allowRunningInsecureContent` | `false` | 不允许混合内容 |
| `nodeIntegrationInWorker` / `nodeIntegrationInSubFrames` | `false` | 显式关闭，避免框架默认值变化 |
| `preload` | `out/preload/index.js`（打包后位于 asar 内） | 唯一注入脚本 |
| `devTools` | 开发 `true` / 生产 `false` | 生产关闭 DevTools 降低攻击面 |

固定原则：

1. **preload 只暴露 §7 白名单**，不暴露 `ipcRenderer` 本体、不暴露 `process`、不暴露 `require`、不暴露任何 `fs`/`path`/`child_process` 能力；
2. 渲染层永远不接触明文 API Key（见基线 §9.1），也不接触 Java 进程句柄；
3. 渲染层拿到的 `token` 只用于 `X-ICP-Token` 请求头，禁止写入 `localStorage`、`sessionStorage`、`document.cookie`、`window.name` 或 URL；
4. 所有 `BrowserWindow` 创建后立即调用 §12.2 的导航加固，不允许遗漏；
5. 禁止使用 Electron 的 `remote` 模块（Electron 45 已移除，仍作为代码评审检查项）。

---

## 3. 目录结构与模块职责

### 3.1 `apps/desktop` 总体结构（对齐基线 §3）

```text
apps/desktop/
├─ electron/
│  ├─ main/
│  │  ├─ index.ts                       # 主进程入口：生命周期与启动/退出编排
│  │  ├─ windows/
│  │  │  ├─ main-window.ts              # 主窗口创建、显示、几何持久化
│  │  │  ├─ floating-window.ts          # 悬浮窗创建、置顶/透明度、Esc/关闭即隐藏
│  │  │  └─ tray.ts                     # 系统托盘图标与菜单
│  │  ├─ backend/
│  │  │  ├─ java-process.ts             # spawn Java、stdio 落盘、退出监控、崩溃恢复
│  │  │  ├─ port-picker.ts              # 18765 → 18774 端口探测
│  │  │  ├─ token.ts                    # crypto.randomBytes(32) 令牌生成与内存持有
│  │  │  ├─ health.ts                   # /api/v1/health 轮询（250 ms / 45 s）
│  │  │  └─ backend-client.ts           # 主进程侧 HTTP 客户端（settings/shutdown）
│  │  ├─ ipc/
│  │  │  ├─ index.ts                    # 统一注册/注销所有 handler，含 sender 校验
│  │  │  ├─ app.ts                      # icp:app:*
│  │  │  ├─ backend.ts                  # icp:backend:*
│  │  │  ├─ window.ts                   # icp:window:*
│  │  │  ├─ shortcut.ts                 # icp:shortcut:*
│  │  │  └─ clipboard.ts                # icp:clipboard:*
│  │  ├─ security/
│  │  │  ├─ csp.ts                      # CSP 注入（生产/开发两套 header）
│  │  │  └─ navigation.ts               # setWindowOpenHandler / will-navigate / 外链白名单
│  │  ├─ store/
│  │  │  └─ window-state.ts             # window-state.json 读写与容错
│  │  ├─ resources/                     # 主进程构建期资源（?asset 引入）
│  │  └─ splash.html                    # 启动画面（本地静态，无脚本、无远程请求）
│  ├─ preload/
│  │  └─ index.ts                       # contextBridge 暴露 window.icp
│  └─ (electron.vite.config.ts 在 apps/desktop 根)
├─ src/                                 # 渲染层（Vue 3 + TS）
│  ├─ main.ts                           # createApp、Pinia、router、Element Plus
│  ├─ App.vue                           # 依据 hash 路由选择 MainLayout / FloatingLayout
│  ├─ router/index.ts                   # hash 路由：/ /history /providers /settings /about /floating
│  ├─ layouts/
│  │  ├─ MainLayout.vue                 # 自绘标题栏 + 侧边导航 + <router-view>
│  │  └─ FloatingLayout.vue             # 悬浮窗框架：拖拽区 + 内容区
│  ├─ views/
│  │  ├─ ChatView.vue                   # 问答
│  │  ├─ HistoryView.vue                # 历史
│  │  ├─ ProvidersView.vue              # 供应商与模型
│  │  ├─ SettingsView.vue               # 设置（含快捷键、悬浮窗透明度/置顶）
│  │  ├─ AboutView.vue                  # 关于
│  │  └─ FloatingView.vue               # 悬浮窗专用页
│  ├─ components/{chat,provider,common}/ # 业务组件
│  ├─ stores/{session,provider,settings,ui}.ts
│  ├─ services/{http,sse-parser,chat-api,provider-api,settings-api}.ts
│  ├─ composables/{useSseChat,useMarkdown,useAutoScroll}.ts
│  ├─ styles/{tailwind.css,element-theme.css}
│  └─ types/                            # 渲染层类型（契约类型来自 shared）
├─ resources/{icon.ico,icon.png,tray.png}
├─ electron.vite.config.ts
├─ tsconfig.json / tsconfig.node.json / tsconfig.web.json
├─ tailwind.config.ts / postcss.config.cjs / vitest.config.ts
├─ electron-builder.yml
└─ package.json
```

> 设计补充：基线 §3 的目录清单是**必须存在的骨架**，不是穷尽列表。本文新增的 `electron/main/windows/splash.html`、`electron/main/resources/` 属于实现细节，不新增渲染层路由、不改变基线列出的任何文件职责；若评审认为目录应严格收敛，可将启动画面改为内联 HTML 字符串，但会牺牲可维护性与 CSP 一致性，故推荐保留独立静态文件并在 TASK-009 中登记。

### 3.2 主进程各文件职责

| 文件 | 职责 | 禁止事项 |
|---|---|---|
| `main/index.ts` | `app.whenReady()` 前后编排：单实例锁、`app.setPath('userData')`、日志初始化、`registerIpcHandlers()`、CSP 注入、启动后端、创建窗口、注册快捷键与托盘；`before-quit` / `will-quit` / `second-instance` 事件 | 不直接写业务 SQL；不创建超过 §2.1 的窗口；不把令牌写入日志 |
| `windows/main-window.ts` | 创建 1280×820 主窗口（`frame:false`、最小 1024×680）、`ready-to-show` 显示、标题固定、最小化/最大化/关闭行为、几何变化去抖保存 | 不调用 `setContentProtection`；不改标题为其他应用名 |
| `windows/floating-window.ts` | 创建 520×420 悬浮窗（范围 380×260–900×720）、`frame:false`、`alwaysOnTop`、`skipTaskbar:false`、Esc 隐藏、关闭即隐藏、透明度/置顶应用 | 不设 `skipTaskbar:true`；V0.3 TASK-092 起提供**默认关闭、仅用户显式开启**的点击穿透开关（`setIgnoreMouseEvents`，不持久化，可从主窗口设置关闭恢复；不用于隐藏/规避）；不随前台应用改名/换图标 |
| `windows/tray.ts` | 托盘图标、tooltip、菜单（显示主窗口 / 悬浮窗 / 打开数据目录 / 退出）、单击行为 | 不提供"隐藏到录屏不可见"类入口 |
| `backend/java-process.ts` | 组装 `java -jar` 命令与环境变量、管道落盘、退出监控、崩溃恢复（3 次，2/5/10 s）、停止（admin/shutdown → 5 s → `taskkill /PID <pid> /T /F`） | 不用 `shell:true`；不把 `ICP_LOCAL_TOKEN` 放进命令行参数 |
| `backend/port-picker.ts` | 在 `127.0.0.1` 上顺序探测 18765–18774，返回首个可用端口 | 不监听 `0.0.0.0`；不一次性随机端口 |
| `backend/token.ts` | `crypto.randomBytes(32).toString('hex')`，进程内存持有，重启时轮换 | 不落盘、不写日志、不打印 |
| `backend/health.ts` | 轮询 `GET http://127.0.0.1:<port>/api/v1/health`，间隔 250 ms，总超时 45 s；判定 `200` 且 `status==='UP'` | 不把 `/health` 之外的失败当作就绪 |
| `backend/backend-client.ts` | 主进程侧调用 `PUT /api/v1/settings`、`POST /api/v1/admin/shutdown`（带 `X-ICP-Token`），统一超时与错误映射 | 不把明文错误报文透传给渲染层 |
| `ipc/index.ts` | 注册/注销全部 handler；每个 handler 做 sender 与参数校验；统一 catch 与日志 | 不动态拼接通道名；不把 `ipcMain` 暴露出去 |
| `ipc/*.ts` | 分域 handler，逻辑保持薄，复杂逻辑下沉到 `backend/`、`windows/`、`store/` | 不在 handler 内做长耗时阻塞（>100 ms）工作 |
| `security/csp.ts` | 通过 `session.defaultSession.webRequest.onHeadersReceived` 注入 CSP | 不在生产使用 `unsafe-eval` / 远程 `script-src` |
| `security/navigation.ts` | `setWindowOpenHandler` 一律 deny、`will-navigate` 拦截、外链协议白名单、权限请求拒绝 | 不允许任何非应用 origin 在窗口内导航 |
| `store/window-state.ts` | `window-state.json` 读取/校验/原子写入/损坏回退 | 不把业务设置写进该文件（业务设置在 `app_setting`，ADR-012） |

### 3.3 preload

`electron/preload/index.ts` 是唯一桥接层：

```ts
// 形状示意：真实实现见 §7.2
import { contextBridge, ipcRenderer } from 'electron';

contextBridge.exposeInMainWorld('icp', {
  app: {
    getInfo: () => ipcRenderer.invoke('icp:app:get-info'),
    // …
  },
  // …
});
```

约束：

- 只允许 import `electron`（`contextBridge`、`ipcRenderer`）与 `packages/shared` 中的**类型与常量**；
- `sandbox:true` 下 preload 的 `require` 受限，只应使用 `electron` 提供的模块；不得尝试 `require('fs')` 等 Node 内置模块；
- preload 构建产物必须是单个 CJS 文件（electron-vite 的 `build.rollupOptions.output.format` 默认即满足），不产生运行时 `node_modules` 依赖；
- preload 不实现业务逻辑、不发请求、不读文件，只做参数透传与事件解绑。

### 3.4 `packages/shared`

`packages/shared/src/ipc.ts` 是 IPC 契约的唯一来源：通道名常量 `IPC_CHANNELS`、`window.icp` 的 TypeScript 类型、事件载荷类型。主进程、preload、渲染层三方都从 `@interview-copilot/shared` 导入，禁止各自手写字符串（避免 §15.5 的一致性检查失败）。

`packages/shared/src/constants.ts` 存放：默认快捷键、默认透明度、窗口默认尺寸、端口基线与回退数量、健康检查参数等常量。**注意**：窗口尺寸/端口等数值以基线为准，shared 中的常量必须与本文表格逐字一致，由 TASK-009 的单测或 `scripts/verify.ps1` 检查。

### 3.5 构建产物 `out/`

electron-vite 构建后（`npm run build`）：

| 产物 | 路径 | 说明 |
|---|---|---|
| 主进程 | `out/main/index.js` | 打包进 `app.asar` |
| preload | `out/preload/index.js` | 打包进 `app.asar` |
| 渲染层 | `out/renderer/index.html` + assets | 打包进 `app.asar`；生产加载入口 |
| 启动画面 | `out/main/splash.html` | 由构建复制；主进程 `loadFile` 加载 |

`out/` 是 electron-builder `files` 的**唯一**来源（基线 §11：`files` 仅 `out/**`）。

---

## 4. 启动流程

### 4.1 启动时序图

```mermaid
sequenceDiagram
    autonumber
    participant U as 用户
    participant M as Electron 主进程
    participant L as 单实例锁
    participant D as 数据目录
    participant P as 端口选择器
    participant T as 令牌生成器
    participant J as Java 子进程
    participant H as 健康检查
    participant W as 窗口
    participant S as 全局快捷键
    participant TR as 系统托盘

    U->>M: 启动 Interview Copilot
    M->>L: app.requestSingleInstanceLock()
    alt 已有实例持有锁
        L-->>M: false
        M-->>U: 本进程立即 app.quit()（已有实例收到 second-instance 并聚焦）
    else 首次启动
        L-->>M: true
        M->>D: 解析数据目录并 app.setPath('userData', …)
        D->>D: 确保 data/、logs/ 存在；读取 window-state.json（损坏则回退默认）
        M->>P: 依次探测 18765 → 18774（最多 10 次）
        P-->>M: 选定 port
        M->>T: crypto.randomBytes(32).toString('hex')
        T-->>M: token（64 位 hex）
        M->>W: 创建启动画面窗口（本地静态 HTML，不加载远程内容）
        M->>J: spawn java -jar app.jar（ICP_DATA_DIR/ICP_PORT/ICP_LOCAL_TOKEN/ICP_LOG_DIR/ICP_ENV）
        M->>H: 广播 backend-status = STARTING
        loop 每 250 ms，最多 45 s
            H->>J: GET http://127.0.0.1:<port>/api/v1/health
            J-->>H: 200 {status:'UP'} 或连接失败
        end
        alt 45 s 内未就绪 / Java 提前退出
            H-->>M: 启动失败
            M->>W: 关闭启动画面
            M->>U: 失败提示（重试 / 打开日志目录 / 退出）
            M->>J: 终止残留 java 进程（taskkill /PID /T /F）
        else 200 且 status = UP
            H-->>M: READY
            M->>W: 创建主窗口 1280×820（加载本地 renderer）
            M->>W: 关闭启动画面，显示并聚焦主窗口
            M->>S: 读取设置后注册全局快捷键
            S-->>M: registered / 冲突
            M->>TR: 创建系统托盘
            M-->>U: 主窗口可交互；悬浮窗按需显示
        end
    end
```

启动顺序与基线 §4 **逐字一致**：

> 单实例锁 → 解析数据目录 → 选端口 → 生成令牌 → spawn Java → 轮询 `GET /api/v1/health`（间隔 250 ms，超时 45 s）→ 就绪后创建主窗口（启动期显示本地启动画面，不加载远程内容）→ 注册快捷键 → 托盘。

### 4.2 启动阶段的四项输入

#### 4.2.1 单实例锁

```ts
const gotLock = app.requestSingleInstanceLock();
if (!gotLock) {
  app.quit(); // 不初始化任何资源
} else {
  app.on('second-instance', focusMainWindow);
  // 继续启动
}
```

必须在 `app.whenReady()` 之前调用；拿不到锁时不得创建窗口、不得 spawn Java、不得写日志文件（避免第二个实例覆盖 `main.log`）。

#### 4.2.2 数据目录

- 生产：`%APPDATA%\InterviewCopilot`；开发：`%APPDATA%\InterviewCopilot-dev`；
- 通过 `app.setPath('userData', dataDir)` 显式设置（在 `whenReady()` 之前完成，保证 `app.getPath('userData')` 与 electron-log 路径一致）；
- 目录结构（与基线 §4 一致）：

```text
%APPDATA%\InterviewCopilot\
├─ data\
│  └─ interview-copilot.db          # Flyway 管理
├─ logs\
│  ├─ main.log                      # Electron 主进程日志（electron-log）
│  └─ server.log                    # Java stdout/stderr 落盘
└─ window-state.json                # 窗口几何（主进程独占）
```

- 启动时 `fs.mkdirSync(dataDir/data, {recursive:true})`、`mkdirSync(logsDir)`；目录不可写时进入 §15 的"数据目录不可写"分支，不静默继续。

#### 4.2.3 端口选择

- 仅绑定 `127.0.0.1`；基线：默认端口 **18765**，被占用时依次尝试 18766–18774（最多 10 次）；
- 实现方式：`net.createServer()` 监听 `127.0.0.1:<port>`，成功即 `close()` 并返回端口；
- 全部占用 → 抛 `PORT_EXHAUSTED`，进入失败提示分支（提示"端口 18765–18774 均被占用"）；
- 探测与 Java 绑定之间存在竞态：若 Java 因 `EADDRINUSE` 退出，按 §5.5 的恢复流程处理（见设计补充）。

> 设计补充：Java 崩溃恢复重启时**重新执行端口探测**（可能换端口）并**重新生成令牌**，然后广播 `STARTING`→`READY`；渲染层在收到 `READY` 后必须重新调用 `icp:backend:get-endpoint` 刷新 `apiBase` 与 `token`，不得沿用旧值。**与 SECURITY 已对齐：每次后端进程重启均重新生成令牌**（令牌轮换边界为每次后端进程启动，同一应用生命周期内不跨进程复用）。

#### 4.2.4 令牌

- `crypto.randomBytes(32).toString('hex')`，即 **32 字节随机数 → 64 位十六进制字符串**；
- 每启动轮换（基线 §9.3）；仅在主进程内存持有，经 `ICP_LOCAL_TOKEN` 环境变量注入 Java；
- **禁止**：写入磁盘、写入日志、拼进命令行参数（`ps`/进程列表可见）、放进 URL、放进 `window.icp` 之外的对象；
- 渲染进程经 `icp:backend:get-endpoint` 获取 `{apiBase, token, status}`，仅用于 `X-ICP-Token` 请求头。

#### 4.2.5 环境变量表（主进程 → Java，逐字对齐基线 §4）

| 环境变量 | 必填 | 值 | 说明 |
|---|---|---|---|
| `ICP_DATA_DIR` | 必填 | `%APPDATA%\InterviewCopilot`（dev：`%APPDATA%\InterviewCopilot-dev`） | Java 侧数据根目录（DB、secrets 等） |
| `ICP_PORT` | 必填 | 18765–18774 中选定值 | Java `server.address=127.0.0.1` 的监听端口 |
| `ICP_LOCAL_TOKEN` | 必填 | 32 字节随机数的 64 位 hex | 本地 API 鉴权令牌（`X-ICP-Token`） |
| `ICP_LOG_DIR` | 可选 | 数据目录下 `logs\` | Java 日志目录；不传时 Java 使用 `ICP_DATA_DIR/logs` |
| `ICP_ENV` | 必传 | `prod` 或 `dev` | 影响 Java 侧 CORS Origin、日志级别等行为 |

> 设计补充：`ICP_ENV` 的取值由 `app.isPackaged` 推导（打包后 `prod`，否则 `dev`）；不接受外部环境变量伪造，避免生产进程被误置为 dev 而放宽 CORS。`ICP_JAVA_BIN` 只影响主进程选择 java 可执行文件，不传给 Java。

### 4.3 启动画面

- 启动画面在 **创建主窗口之前**显示，覆盖"后端冷启动数秒无窗口"的观感缺口（TASK-052 实现）；
- 内容：产品名 "Interview Copilot"、`AI 辅助` 徽标、进度条动画、"正在启动本地服务…"；
- 加载方式：`splashWindow.loadFile(join(__dirname, 'splash.html'))`（file://，随 `out/main` 一起构建），
  `frame:false`、`resizable:false`、`movable:true`、`minimizable/maximizable/fullscreenable:false`、
  `skipTaskbar:true`、`center:true`、`show:false` + `ready-to-show` 后 `show()`；
  `webPreferences`：`contextIsolation:true`、`nodeIntegration:false`、`sandbox:true`、**无 preload**；
- **CSP 默认拒绝**：`splash.html` 内联 `<meta http-equiv="Content-Security-Policy">` 为
  `default-src 'none'; style-src 'unsafe-inline'; script-src 'none'; img-src 'none'; font-src 'none'; connect-src 'none'`，
  即只允许内联样式，**不允许任何脚本或远程资源**；
- 关闭时机：**后端进入 READY 或 FAILED 之后**由主进程 `closeSplash()`（`destroy()`，幂等），随后显示主窗口；
  失败分支走 §4.4 的原生对话框，不在启动画面内做交互；
- 启动画面窗口**不注册 IPC**、无 preload，其 `webContents` 不参与 §7 的 sender 白名单。

> 实现取值：窗口 420×220、居中；`skipTaskbar:true`（不在任务栏留临时项）。
> 未实现"<300 ms 跳过显示"（需要首帧计时，收益有限）；启动画面出现时刻未单独插桩记录（见 TEST-REPORT 批次 51）。

### 4.4 启动失败提示分支

判定与提示：

| 失败点 | 判定 | 提示文案（原生 `dialog.showMessageBox`） | 按钮 |
|---|---|---|---|
| Java 可执行文件不存在 / 不可执行 | `spawn` 的 `error` 事件（`ENOENT`/`EACCES`） | "本地服务启动失败：找不到 Java 运行时。请重新安装应用或打开日志目录查看详情。" | 重试 / 打开日志目录 / 退出 |
| jar 缺失 | 启动前 `fs.existsSync(jarPath)` 为假 | "本地服务启动失败：缺少 server/app.jar。" | 打开日志目录 / 退出 |
| 端口耗尽 | 18765–18774 均不可用 | "本地服务启动失败：端口 18765–18774 均被占用，请关闭占用程序后重试。" | 重试 / 打开日志目录 / 退出 |
| 健康检查 45 s 超时 | 轮询超时 | "本地服务启动超时（45 秒），请查看日志。" | 重试 / 打开日志目录 / 退出 |
| Java 在 READY 前退出 | `child.on('exit')` 且未 READY | "本地服务已退出（code=…），请查看日志。" | 重试 / 打开日志目录 / 退出 |
| 数据目录不可写 | `mkdirSync` / 写测试文件抛错 | "无法写入数据目录，请检查权限或磁盘空间。" | 打开数据目录 / 退出 |

失败收尾（顺序）：

1. 置 `isQuitting = true` 前先停止健康检查轮询（`AbortController.abort()`）；
2. 关闭启动画面；
3. 若 Java 进程仍在，执行 §5.6 的强制终止并等待 `exit`；
4. 失败原因、端口、退出码写入 `main.log`（不写令牌与 Key）；
5. 弹窗；用户选择"退出"后走 §6 的退出路径（此时后端已不可用，跳过 `admin/shutdown`，直接 `app.exit(0)`）。

> 设计补充：**启动阶段（READY 之前）失败不消耗最多 3 次连续失败重启预算**，直接进入上述提示，由用户点击"重试"重新走"端口 → 令牌 → spawn → 健康检查"；最多 3 次连续失败重启预算（2/5/10 s）只用于 **READY 之后**的 Java 异常退出（§5.5，稳定运行 30 s 后计数清零）。理由：启动失败通常为环境问题，自动重试会拉长用户等待并在 45 s × N 后仍失败；该划分与基线"崩溃恢复"的语义（运行中崩溃）一致，评审确认后回填基线。

---

## 5. Java 进程管理

### 5.1 路径解析：prod vs dev

| 场景 | jar 路径 | java 可执行路径 |
|---|---|---|
| 生产（`app.isPackaged === true`） | `path.join(process.resourcesPath, 'server', 'app.jar')` | `path.join(process.resourcesPath, 'runtime', 'bin', 'java.exe')` |
| 开发（`app.isPackaged === false`） | `path.resolve(app.getAppPath(), '..', 'server', 'target', 'interview-copilot-server-0.1.0.jar')`（`app.getAppPath()` = `apps/desktop`） | `ICP_JAVA_BIN` → `%JAVA_HOME%\bin\java.exe` → `java`（PATH） |

- 生产 jar 来自 electron-builder `extraResources`：`server/app.jar`；运行时来自 `extraResources`：`runtime/**`（jlink 裁剪产物，基线 §11）；
- 开发 jar 来自 `mvn -f apps/server/pom.xml -DskipTests package` 的产物 `apps/server/target/interview-copilot-server-0.1.0.jar`；
- dev 下主进程**同样 spawn 系统 `java` + 本地 jar**，与生产同一代码路径，只替换 java 路径与 jar 位置（基线 §4）；
- `ICP_JAVA_BIN` 覆盖 java 路径（测试用），优先级最高，生产/开发都生效；其值必须是存在的文件，否则按"Java 可执行文件不存在"处理并记录日志。

启动前校验（任一失败即进入 §4.4）：

1. jar 文件存在且可读；
2. java 可执行文件存在（`ICP_JAVA_BIN` 显式指定时不做 PATH 回退）；
3. `app.isPackaged` 为真时，`runtime/bin/java.exe` 与 `server/app.jar` 必须位于 `process.resourcesPath` 下；
4. 数据目录与日志目录可写。

### 5.2 spawn 参数与 stdio

```ts
// spawn 前构造过滤后的 env：仅白名单系统变量 + 基线 5 个 ICP_* 变量；
// 不整体展开 process.env，ICP_JAVA_BIN 及任何非基线变量都不会透传给 Java
const SYSTEM_ENV_ALLOWLIST = [
  'PATH', 'SystemRoot', 'windir', 'TEMP', 'TMP',
  'USERPROFILE', 'APPDATA', 'LOCALAPPDATA', 'USERNAME', 'COMPUTERNAME',
  'JAVA_HOME',                 // 仅开发模式用于定位 java，不承载密钥
] as const;

const childEnv: NodeJS.ProcessEnv = {};
for (const key of SYSTEM_ENV_ALLOWLIST) {
  const value = process.env[key];
  if (value !== undefined) childEnv[key] = value;
}
// 基线 §4 环境变量清单（全部显式赋值，不从父进程继承）
Object.assign(childEnv, {
  ICP_DATA_DIR: dataDir,
  ICP_PORT: String(port),
  ICP_LOCAL_TOKEN: token,
  ICP_LOG_DIR: logsDir,
  ICP_ENV: env,
});

const child = spawn(javaBin, ['-Dfile.encoding=UTF-8', '-jar', jarPath], {
  windowsHide: true,          // 不弹控制台窗口
  detached: false,            // 子进程随主进程退出
  cwd: app.isPackaged ? process.resourcesPath : app.getAppPath(),
  env: childEnv,
  stdio: ['ignore', 'pipe', 'pipe'],
});
```

约定：

- **不传 `shell:true`**，避免命令拼接与注入；
- 端口与令牌只走环境变量，**不进 argv**（基线 §4：环境变量注入 Java）；
- `stdout`/`stderr` 必须被消费（管道到文件），否则管道缓冲写满会阻塞 Java；
- `windowsHide:true` 保证不出现黑框；`detached:false` 保证主进程异常退出时由 §5.6 兜底清理；
- 记录启动信息：`pid`、`port`、`jar`、`javaBin`、`ICP_ENV`（**不记录 token**）；
- **env 过滤**：`spawn` 前只按白名单构造 `childEnv`（系统变量白名单 + 基线 §4 的 5 个 `ICP_*`），不整体展开 `process.env`；`ICP_JAVA_BIN` 仅由主进程消费、不传给 Java；父进程携带的其他 `ICP_*` 或环境变量不会泄漏给 Java 进程。

### 5.3 stdout/stderr 日志落盘

- 位置：`<dataDir>\logs\server.log`（基线 §4）；
- 打开方式：`fs.createWriteStream(serverLogPath, { flags: 'a' })`；每次启动写入分隔横幅：

```text
===== [2026-11-30T09:25:51.123Z] java start pid=12345 port=18765 env=prod =====
```

- `child.stdout.pipe(serverLogStream)`、`child.stderr.pipe(serverLogStream)`，同一文件按到达顺序交错写入；
- 每次启动（含崩溃重启）重新追加，不覆盖历史；
- 进程退出后 `serverLogStream.end()`，并在 `main.log` 记录退出码/信号；
- 日志脱敏：**统一使用 SECURITY.md §10.2 的日志 appender 脱敏规则**（覆盖 `sk-*`、`Bearer`、`x-api-key`、`X-ICP-Token`、64 位 hex 令牌、含用户名的路径等），`main.log` 与 `server.log` 共用同一规则；Java 侧不得输出明文 Key，主进程另做兜底。本文不维护脱敏清单，避免与 SECURITY 漂移。

> 设计补充：V0.1 不做 `server.log` 轮转，避免引入额外依赖；单次会话日志量可控。若后续需要，使用 `electron-log` 的 `maxSize` 机制或按 10 MB 轮转（列入技术债，不阻塞 V0.1）。

### 5.4 健康检查

```ts
const deadline = Date.now() + 45_000;              // 总超时 45 s
while (Date.now() < deadline) {
  if (backendExited) throw new BackendStartError('EXITED_BEFORE_READY');
  try {
    const res = await fetch(`http://127.0.0.1:${port}/api/v1/health`, {
      signal: AbortSignal.timeout(1_000),
    });
    if (res.ok) {
      const body = await res.json();
      if (body.status === 'UP') return;            // 判定就绪
    }
  } catch {
    // 单次连接失败属正常（Java 尚未监听），继续轮询
  }
  await delay(250);                                // 间隔 250 ms
}
throw new BackendStartError('HEALTH_TIMEOUT');
```

- 端点：`GET http://127.0.0.1:<port>/api/v1/health`（公开，不带令牌）；
- 成功判定：HTTP 200 **且** `status === 'UP'`；`status` 为其他的视为未就绪；
- 轮询期间每秒检查一次 Java 进程是否已退出，退出则立即失败，不必等满 45 s；
- 就绪后不再持续轮询；运行期可用性由 Java 进程 `exit` 事件与渲染层请求错误反映（V0.1 不做周期性健康探测，避免日志噪音）。

### 5.5 崩溃恢复

触发条件：Java 在 **READY 之后** 非预期退出（`exit` 事件且 `isQuitting === false` 且非本次主动停止）。

处理（基线：Java 异常退出时主进程**首次即弹窗提示**，并最多 **3 次**自动重启，指数退避 **2 s / 5 s / 10 s**；仍失败则提供"打开日志目录"）：

```text
Java 异常退出（READY 之后）
  ├─ 弹窗提示（非阻塞）："本地服务异常退出，正在自动重启（第 N/3 次）"
  │    按钮：知道了 / 打开日志目录
  ├─ 广播 backend-status = STARTING（message = "本地服务重启中"）
  ├─ 销毁旧句柄、结束旧日志流
  ├─ 第 1 次：等待 2 s → 重新端口探测 → 新令牌 → spawn → 健康检查（45 s）
  │    ├─ 成功 → 广播 READY；渲染层重新拉取 endpoint
  │    └─ 失败 → 进入第 2 次
  ├─ 第 2 次：等待 5 s → 同上
  ├─ 第 3 次：等待 10 s → 同上
  └─ 3 次连续失败
       ├─ 广播 backend-status = FAILED
       ├─ 弹窗："本地服务多次启动失败"（按钮：打开日志目录 / 退出）
       └─ 不再自动重试，悬浮窗/主窗口保持显示但功能不可用
```

补充规则：

- 弹窗时机：**每次进入崩溃恢复流程的首次异常退出都立即弹窗**（与基线"Java 异常退出时主进程弹窗提示"一致）；同一次恢复窗口内（3 次尝试期间）再次崩溃只更新状态条与日志，不重复弹阻塞窗，避免连续打扰；
- 「最多 3 次」的计数口径：指**连续失败计数上限**，从一次异常退出开始累计，每次重启失败 +1；成功 READY 且**稳定运行 30 s** 后计数清零；它**不是**应用生命周期内的总重启次数，第 N 次尝试的 N 必须写入弹窗与状态条文案；
- 重启期间主窗口不关闭、不重建，仅切换 backend 状态；
- 每次重启都重新执行 §4.2.3 端口探测与 §4.2.4 令牌生成（防止端口被抢占、令牌失效）；**与 SECURITY 已对齐：每次后端进程重启均重新生成令牌**；
- 崩溃原因（exit code、signal、最后 20 行 server.log）写入 `main.log` 并在"打开日志目录"中可查；
- 用户主动从托盘退出时置 `isQuitting = true`，`exit` 事件不再触发恢复；
- READY 之前的启动失败见 §4.4，不占用本节"最多 3 次"的连续失败计数。

### 5.6 退出流程与残留进程清理

退出顺序（逐字对齐基线 §4）：

1. 拦截 `before-quit`（仅第一次生效，置 `isQuitting = true`）；
2. `POST http://127.0.0.1:<port>/api/v1/admin/shutdown`，带 `X-ICP-Token`，超时 3 s；
3. 等待 Java 进程 `exit` 事件，**最多 5 s**；
4. 5 s 内未退出 → `taskkill /PID <pid> /T /F`（`spawn('taskkill', ['/PID', String(pid), '/T', '/F'], { windowsHide: true })`），再次等待 ≤2 s；
5. 强制结束仍失败（权限/句柄）→ 记录错误日志，继续退出，但**不**掩盖问题；
6. `globalShortcut.unregisterAll()`、托盘 `destroy()`、关闭所有窗口、结束日志流；
7. `app.exit(0)`（不回到 `before-quit` 循环）。

无残留进程验证（验收/冒烟使用，PowerShell 5.1 兼容）：

```powershell
# 1) 端口释放检查：退出后应无输出
Get-NetTCPConnection -LocalPort 18765,18766,18767,18768,18769,18770,18771,18772,18773,18774 `
  -ErrorAction SilentlyContinue | Select-Object LocalAddress,LocalPort,OwningProcess

# 2) 进程检查：退出后应无输出（按内置运行时路径过滤）
Get-Process -Name java -ErrorAction SilentlyContinue |
  Where-Object { $_.Path -like '*\InterviewCopilot\*' -or $_.Path -like '*\resources\runtime\bin\java.exe' }

# 3) 兜底：任何残留 java 进程（开发机可能还有其他 Java，需人工确认路径）
tasklist /FI "IMAGENAME eq java.exe" /FO CSV

# 4) 主进程检查：退出后应无 Interview Copilot 进程
Get-Process -Name "Interview Copilot" -ErrorAction SilentlyContinue
```

判定标准：退出后 **2 s 内**上述 1、2、4 项为空；第 3 项在开发机可能有其他 Java 进程，仅用于定位。

> 设计补充：`taskkill /T` 会连带结束 Java 可能派生的子进程；若未来 Java 侧改用外部进程，需同步评估 `/T` 的副作用。不得使用 `taskkill /IM java.exe`（会误杀用户其他 Java 进程）。

---

## 6. 退出流程与单实例行为

### 6.1 退出时序图

```mermaid
sequenceDiagram
    autonumber
    participant U as 用户
    participant M as Electron 主进程
    participant W as 窗口 / 托盘
    participant J as Java 子进程

    U->>M: 托盘"退出" / app.quit()（含系统关机、任务管理器结束前的正常路径）
    M->>M: before-quit 拦截（仅一次），isQuitting = true
    M->>M: 停止健康检查、停止崩溃恢复计时器
    M->>J: POST /api/v1/admin/shutdown（X-ICP-Token，超时 3 s）
    alt 请求成功且进程在 5 s 内退出
        J-->>M: exit 事件（code=0）
    else 请求失败 / 5 s 未退出
        M->>J: taskkill /PID <pid> /T /F
        J-->>M: exit 事件（强制）
    end
    M->>M: 释放 stdin/stdout 流，结束 server.log
    M->>W: globalShortcut.unregisterAll()、tray.destroy()、关闭窗口
    M->>M: 广播 backend-status = STOPPED（窗口销毁前尽力发送）
    M->>M: 刷新 window-state.json；关闭 main.log
    M->>U: app.exit(0)
```

### 6.2 退出判定与边界

| 事件 | 行为 |
|---|---|
| 主窗口关闭按钮 | `tray.enabled = true` 时 `preventDefault()` + `hide()`，不退出；`tray.enabled = false` 时触发 `app.quit()`（走完整退出流程） |
| 悬浮窗关闭按钮 | 一律 `preventDefault()` + `hide()`，不退出、不销毁（基线：关闭即隐藏） |
| 托盘"退出" | `app.quit()` → 完整退出流程 |
| `window-all-closed` | Windows 下**不**自动退出（托盘常驻）；仅当 `tray.enabled = false` 且所有窗口已关闭时 `app.quit()` |
| 系统关机 / 注销 | Electron 收到退出信号，尽力执行 `admin/shutdown`；超时由 OS 结束进程，允许 Java 被强杀（不阻塞关机） |
| 主进程崩溃 | 无法保证优雅退出；下次启动时由 `single instance` 与端口占用自检（见 §15）保证可用性，安装包冒烟需覆盖 |

> 设计补充：`tray.enabled`（默认 `true`，基线 §6.2 的默认设置项）决定托盘是否存在与"关闭主窗口"的语义。该设置已在设置页「托盘与隐私 → 启用系统托盘」暴露（`TraySettings.vue`；修改后保存、重启生效）；读取失败时按 `true` 处理。

> **已知冲突（2026-12-29 审查，待 ADR 决策）**：上表「主窗口关闭按钮」「window-all-closed」与 PRD FR-002（关闭主窗口=退出应用、不实现关闭到托盘）、TASK-PLAN.md TASK-047 及当前代码不一致；实际代码为主窗口 close 仅持久化几何后销毁，window-all-closed 直接 pp.quit()（有悬浮窗时因仍有窗口不会触发）。在 Lead 批准 ADR 前，不把本节作为现行行为依据；见 docs/reports/V0.3-ENGINEERING-AUDIT-2026-12-29.md §2。

### 6.3 单实例二次启动行为

- 第二个进程 `app.requestSingleInstanceLock()` 返回 `false` → 立即 `app.quit()`，**不**创建窗口、不写日志、不 spawn Java；
- 第一个进程收到 `'second-instance'` 事件：

```ts
app.on('second-instance', () => {
  if (!mainWindow) {
    pendingFocus = true;              // 启动中：主窗口 ready 后立即显示并聚焦
    return;
  }
  if (mainWindow.isMinimized()) mainWindow.restore();
  mainWindow.show();
  mainWindow.focus();
});
```

- 行为约定：**聚焦已有主窗口**（基线任务要求），不新建窗口、不重启后端、不重复注册快捷键；
- 若主窗口处于"关闭到托盘"的隐藏状态，二次启动表现为"从托盘唤出"；
- 若首个实例仍在启动画面阶段，第二个实例退出，首个实例在 `ready-to-show` 后聚焦（`pendingFocus`）；
- 任务栏缩略图/单击行为由 Windows 与 `BrowserWindow` 默认行为决定，不额外定制。

> 设计补充：二次启动**不**同时显示悬浮窗，避免打断用户当前工作；用户需要悬浮窗时用 `Ctrl+Shift+Space` 或托盘菜单。

---

## 7. IPC 专章

### 7.1 通道表（与基线 §5 完全一致）

命名规则：请求 `icp:<domain>:<action>`（`invoke`/`handle`）；事件 `icp:event:<name>`（`send`/`on`）。类型定义放 `packages/shared/src/ipc.ts`。

| 通道 | 方向 | 入参 | 返回/载荷 |
|---|---|---|---|
| `icp:app:get-info` | invoke | — | `{version, platform:'win32', dataDir, isDev}` |
| `icp:app:open-external` | invoke | `{url}` | `{ok}`，仅 http/https |
| `icp:app:open-data-dir` | invoke | — | `{ok}`（E2E 模式下不真正打开资源管理器） |
| `icp:app:open-log-dir` | invoke | — | `{ok, code?, message?}`；打开 `<dataDir>\logs`，目录缺失时回退到数据目录 |
| `icp:backend:get-endpoint` | invoke | — | `{apiBase, token, status, message?}` |
| `icp:event:backend-status` | event | — | `{status:'STARTING'\|'READY'\|'FAILED'\|'STOPPED', message?}` |
| `icp:window:minimize` / `maximize` / `close` | invoke | — | `{ok}`（作用于发起窗口） |
| `icp:window:is-maximized` | invoke | — | `{maximized}` |
| `icp:window:toggle-floating` | invoke | — | `{visible}` |
| `icp:window:open-main` | invoke | — | `{ok}` |
| `icp:window:set-always-on-top` | invoke | `{enabled}` | `{ok, enabled, applied, target:'floating'}`（仅悬浮窗；未创建时 `applied:false`） |
| `icp:window:set-opacity` | invoke | `{opacity}` | `{ok, opacity, applied, target:'floating'}`，范围 0.6–1.0（越界 clamp） |
| `icp:window:set-ignore-mouse-events` | invoke | `{ignore: boolean}` | `{ok, ignore, applied, target:'floating'}`（**TASK-092 V0.3 技术验证**：仅悬浮窗点击穿透；未创建时 `applied:false` 并记录状态，创建/显示时套用；不持久化；非法入参 `{ok:false, code:'INVALID_ARGUMENT'}`） |
| `icp:window:set-native-theme` | invoke | `{theme:'system'\|'light'\|'dark'}` | `{ok}`；只改 `nativeTheme.themeSource`（原生控件/滚动条），不影响页面内容 |
| `icp:event:window-maximized` | event | — | `{maximized:boolean}`；主窗口最大化/还原时广播，用于标题栏图标同步 |
| `icp:shortcut:list` | invoke | — | `{items:[{action,accelerator,registered}]}` |
| `icp:shortcut:update` | invoke | `{action,accelerator}` | `{ok, conflict?:string}` |
| `icp:event:shortcut-triggered` | event | — | `{action:'toggle_floating'\|'quick_send'}` |
| `icp:clipboard:write-text` | invoke | `{text}` | `{ok}` |

补充（V0.3 TASK-092 技术验证）：icp:window:set-ignore-mouse-events 是 V0.1 冻结基线 §5 表之外的新增 IPC，按 ARCHITECTURE.md §7.3「新增 IPC 通道」流程登记在本表（不改基线正文）；默认关闭、只能由用户从设置页「点击穿透（技术验证）」开关或经白名单 preload 方法 window.icp.window.setIgnoreMouseEvents({ignore}) 调用，仅作用于悬浮窗，ignore:false 恢复鼠标交互；不持久化，重启/销毁后默认关闭。

补充说明（不引入新通道）：

1. `icp:window:minimize`、`icp:window:maximize`、`icp:window:close` 是**三个独立通道**，表中合并展示；均作用于 `event.sender` 所属窗口。
2. `icp:event:backend-status` 是**主进程 → 所有窗口**的广播事件（主窗口与悬浮窗都收到），不携带 token 或敏感数据。
3. `icp:event:shortcut-triggered` 由主进程在全局快捷键触发时发送给悬浮窗（`quick_send` 时同时显示并聚焦悬浮窗）。
4. `icp:backend:get-endpoint` 返回的 `token` 只允许在渲染进程内存中使用；`status` 与 `backend-status` 事件保持同构。
5. 除上表外**不得新增通道**；需要新能力时先改基线与 `packages/shared/src/ipc.ts`，再改主进程/preload，最后改渲染层（顺序不可逆）。
6. 通道数量随任务演进（当前 **17 个 invoke + 3 个 event**）：`set-native-theme`（TASK-048）、`open-log-dir` 与 `window-maximized`（TASK-052）均已在本表登记；`apps/desktop/test/ipc-contract.test.ts` 会断言通道集合与 preload 订阅一致。

### 7.2 preload 暴露的 `window.icp` 接口定义

以下 TypeScript 定义放在 `packages/shared/src/ipc.ts`，preload 与渲染层共用；preload 在 `contextBridge.exposeInMainWorld('icp', api)` 时按此形状实现。

```ts
// packages/shared/src/ipc.ts（契约定义，唯一来源）

/** 主进程 → Java 子进程的后端状态 */
export type BackendStatus = 'STARTING' | 'READY' | 'FAILED' | 'STOPPED';

export interface AppInfo {
  version: string;
  platform: 'win32';
  dataDir: string;
  isDev: boolean;
}

export interface OpenExternalInput {
  url: string;
}

export interface BackendEndpoint {
  apiBase: string;
  token: string;
  status: BackendStatus;
  message?: string;
}

export interface BackendStatusEvent {
  status: BackendStatus;
  message?: string;
}

export type ShortcutAction = 'toggle_floating' | 'quick_send';

export interface ShortcutItem {
  action: ShortcutAction;
  accelerator: string;   // Electron accelerator，如 "CommandOrControl+Shift+Space"
  registered: boolean;
}

export interface ShortcutUpdateInput {
  action: ShortcutAction;
  accelerator: string;
}

export interface ShortcutUpdateResult {
  ok: boolean;
  conflict?: string;
}

export interface ShortcutTriggeredEvent {
  action: ShortcutAction;
}

export interface WindowToggleFloatingResult {
  visible: boolean;
}

export interface SetAlwaysOnTopInput {
  enabled: boolean;
}

export interface SetOpacityInput {
  opacity: number;
}

export interface IcpApi {
  app: {
    getInfo(): Promise<AppInfo>;
    openExternal(input: OpenExternalInput): Promise<{ ok: boolean }>;
    openDataDir(): Promise<{ ok: boolean }>;
  };
  backend: {
    getEndpoint(): Promise<BackendEndpoint>;
    /** 订阅后端状态；返回退订函数 */
    onStatus(callback: (event: BackendStatusEvent) => void): () => void;
  };
  window: {
    minimize(): Promise<{ ok: boolean }>;
    maximize(): Promise<{ ok: boolean }>;
    close(): Promise<{ ok: boolean }>;
    isMaximized(): Promise<{ maximized: boolean }>;
    toggleFloating(): Promise<WindowToggleFloatingResult>;
    openMain(): Promise<{ ok: boolean }>;
    setAlwaysOnTop(input: SetAlwaysOnTopInput): Promise<{ enabled: boolean }>;
    setOpacity(input: SetOpacityInput): Promise<{ opacity: number }>;
  };
  shortcut: {
    list(): Promise<{ items: ShortcutItem[] }>;
    update(input: ShortcutUpdateInput): Promise<ShortcutUpdateResult>;
    /** 订阅快捷键触发；返回退订函数 */
    onTriggered(callback: (event: ShortcutTriggeredEvent) => void): () => void;
  };
  clipboard: {
    writeText(input: { text: string }): Promise<{ ok: boolean }>;
  };
}

declare global {
  interface Window {
    icp: IcpApi;
  }
}

export {}; // 使 declare global 生效（模块文件）
```

映射规则（通道 → 方法）：去掉 `icp:` 前缀，按 `<domain>.<camelCase(action)>` 命名；`is-maximized` → `isMaximized`，`set-always-on-top` → `setAlwaysOnTop`，`set-opacity` → `setOpacity`，`write-text` → `writeText`，`toggle-floating` → `toggleFloating`，`open-data-dir` → `openDataDir`。`icp:event:*` 对应 `onXxx(cb): () => void`。

### 7.3 参数校验与错误返回约定

统一分三层：

**第一层：preload 形状校验（可选但推荐）**

preload 只做轻量类型守卫（`typeof input?.url === 'string'`），非法入参直接 `Promise.reject(new TypeError('…'))`，不把脏数据发给主进程。preload 不抛业务错误。

**第二层：主进程 handler 校验（强制）**

每个 handler 第一行校验入参，规则：

| 通道 | 校验规则 |
|---|---|
| `icp:app:open-external` | `url` 为字符串且 ≤2048 字符；经 §12.3 白名单校验 |
| `icp:window:set-always-on-top` | `enabled` 为 boolean（兼容旧字段 `value` 的 boolean）；**不限制发起窗口**（主窗口设置页 `FloatingSettings.vue` 与悬浮窗渲染层均可调用），只作用于悬浮窗；非法参数返回 `{ok:false, code:'INVALID_ARGUMENT'}` |
| `icp:window:set-opacity` | `opacity` 必须为 number（兼容旧字段 `value`）；**不限制发起窗口**（主窗口设置页与悬浮窗均可调用），只作用于悬浮窗；主进程按 0.6–1.0 clamp（NaN/Infinity 回退默认 0.92）；非 number 返回 `{ok:false, code:'INVALID_ARGUMENT'}` |
| `icp:window:set-ignore-mouse-events`（TASK-092） | `ignore` 必须为 boolean（其他类型/缺失返回 `{ok:false,code:'INVALID_ARGUMENT'}`，不抛异常）；只作用于悬浮窗；主窗口/悬浮窗的渲染层均可调用（设置页在主窗口） |
| `icp:shortcut:update` | `action` ∈ `{toggle_floating, quick_send}`；`accelerator` 为字符串且能被 Electron 解析、包含至少一个修饰键 |
| `icp:clipboard:write-text` | `text` 为字符串；长度上限 1 MB（防止渲染层误传巨大文本导致 IPC 序列化卡顿） |
| 其余无参通道 | 不接收额外参数；忽略多余参数但记录 debug 日志 |

校验失败的处理：

- `invoke` 通道**抛出普通 `Error`**（消息前缀 `[icp] <channel>: <reason>`），由渲染层 `try/catch` 捕获并映射为中文 Toast；
- 不新增 IPC 错误码枚举（基线 §7.4 的错误码是后端 API 语义，禁止挪用于 IPC，也禁止随意新增）；
- 主进程日志记录 `debug` 级别的通道名与原因，**不**记录入参原文中的敏感内容（如剪贴板文本）。

**第三层：可预期业务失败的返回约定**

| 情况 | 返回 |
|---|---|
| 外链协议不在白名单 | `{ok:false}`（`openExternal`） |
| 快捷键被其他程序占用 | `{ok:false, conflict:'该快捷键已被系统或其他程序占用'}`（`shortcut:update`） |
| 快捷键格式非法 | 抛 `Error`（属于参数校验失败，不是冲突） |
| 剪贴板写入失败 | `{ok:false}` |
| 打开数据目录失败 | `{ok:false}` 并记录错误日志 |
| 悬浮窗不存在 | `toggleFloating` 动态创建后返回 `{visible:true}`；创建失败则抛 `Error` |

**渲染层约定**：`src/services/ipc.ts` 统一封装 `window.icp`，把异常转换为 `{ok:false, message}` 的 UI 结果；页面组件不直接写 `try/catch`，也不直接访问 `window.icp`（便于单测与后续替换）。

### 7.4 事件订阅与退订规范

preload 端实现（示意）：

```ts
function subscribe<T>(
  channel: string,
  callback: (payload: T) => void,
): () => void {
  const listener = (_event: Electron.IpcRendererEvent, payload: T) => callback(payload);
  ipcRenderer.on(channel, listener);
  return () => ipcRenderer.removeListener(channel, listener);
}
```

规范：

1. `onStatus` / `onTriggered` **必须返回退订函数**；渲染层在 `onMounted` 订阅、在 `onUnmounted` 退订，禁止只订阅不退订（窗口复用/HMR 会导致监听器累积）；
2. 订阅去重由渲染层负责：`stores/ui.ts` 在应用启动时订阅一次，把最新状态存入 Pinia；组件只读 store，不重复订阅；
3. 事件载荷必须是可结构化克隆的纯对象，禁止传函数、`Error`、`Buffer`、类实例；
4. 事件不承担请求-响应语义；需要返回值的一律走 `invoke`；
5. `icp:event:backend-status` 的订阅必须在主窗口加载完成后立即建立，避免错过 `STARTING` → `READY` 的转换；`getEndpoint()` 作为兜底获取当前状态；
6. 主进程发送事件前检查 `webContents.isDestroyed()`，窗口销毁后不发送；
7. 事件通道不得携带 `token`、API Key、提示词内容、剪贴板原文。

> 设计补充：`icp:event:shortcut-triggered` 仅发送给悬浮窗的 `webContents`；若悬浮窗尚未创建，先创建并显示，再发送（`did-finish-load` 后），保证事件不丢。主窗口不订阅该事件。

### 7.5 禁止暴露 Node API

硬性要求（代码评审逐条检查）：

- preload 中**禁止**出现 `require('fs')`、`require('path')`、`require('child_process')`、`require('os')`、`process`、`Buffer`、`globalThis.require`；
- **禁止** `contextBridge.exposeInMainWorld('ipcRenderer', ipcRenderer)`；
- **禁止** 暴露 `webContents`、`BrowserWindow`、`shell` 原始对象；
- **禁止** 暴露可执行任意通道的通用方法（如 `invoke(channel, ...args)`）；
- **禁止** 通过 `contextBridge.exposeInMainWorld` 暴露 `electron` 命名空间；
- 渲染层若需系统能力（打开数据目录、外链、剪贴板），只能使用 §7 表内方法。

### 7.6 handler 注册与 sender 校验

- 所有 handler 在 `app.whenReady()` 后、创建窗口前统一注册；退出时不需逐个 `removeHandler`（进程结束即释放），但 HMR/测试场景需支持 `unregisterAllIpcHandlers()`；
- 每个 `invoke` handler 先调用 `assertTrustedSender(event)`：

```ts
function assertTrustedSender(event: IpcMainInvokeEvent): void {
  const url = event.senderFrame?.url ?? '';
  const devOrigin = process.env.ELECTRON_RENDERER_URL ?? '';   // electron-vite dev server
  const isDevPage = devOrigin !== '' && url.startsWith(devOrigin);
  const isProdPage = url.startsWith('file://') && url.includes('/out/renderer/index.html');
  if (!isDevPage && !isProdPage) throw new Error('[icp] untrusted sender');
}
```

- `icp:window:*` 通过 `BrowserWindow.fromWebContents(event.sender)` 定位发起窗口，不使用全局变量猜测；
- 所有 handler 用 `ipcMain.handle`，禁止 `ipcMain.on` + 手动回包（易漏错误处理）；
- handler 内不得阻塞超过 100 ms；需要等待的操作（如快捷键重注册）异步完成后再 resolve。

> 设计补充：`senderFrame` 在窗口销毁瞬间可能为 `null`，此情况一律拒绝并记录 warn；启动画面窗口与 DevTools 窗口不在白名单内。

---

## 8. 窗口管理

### 8.1 主窗口

规格（基线 §5）：

| 属性 | 值 |
|---|---|
| 尺寸 | 1280×820 |
| 最小尺寸 | 1024×680 |
| 边框 | `frame: false`，自绘标题栏 |
| 标题 | `Interview Copilot`（常显，不随内容变化） |
| 背景色 | 深色（`#0f172a`），避免 `ready-to-show` 白屏 |
| 显示时机 | `ready-to-show` 后 `show()` + `focus()` |
| 路由 | `#/`（问答），侧边导航切换 `/history`、`/providers`、`/settings`、`/about` |
| 图标 | 应用图标（资源经 `?asset` 导入；生产使用 exe 内嵌图标） |

行为：

| 操作 | 行为 |
|---|---|
| 显示 | `ready-to-show` 自动显示；托盘单击/二次启动时 `restore()` + `show()` + `focus()` |
| 最小化 | `win.minimize()`；不销毁、不隐藏托盘 |
| 最大化 / 还原 | `win.isMaximized() ? win.unmaximize() : win.maximize()`；自绘标题栏按钮点击后调用 `icp:window:is-maximized` 刷新图标状态；窗口 `resize` 事件 100 ms 去抖后同样刷新（覆盖系统级最大化/还原） |
| 关闭 | 见 §6.2：托盘启用时隐藏，否则退出 |
| 标题更新 | `page-title-updated` 事件 `preventDefault()`，固定为 `Interview Copilot`（防止渲染层改标题伪装） |
| 几何变化 | `resize` / `move` 去抖 200 ms 写入 `window-state.json`；最大化时记录 `isMaximized` 而不记录最大化后的 bounds |

> 设计补充：自绘标题栏高度 40 px，`-webkit-app-region: drag`；最小化/最大化/关闭按钮为 `no-drag`。双击标题栏的最大化行为由渲染层在 `dblclick` 时调用 `icp:window:maximize` 实现（与按钮行为一致），不依赖 OS 隐式行为。

### 8.2 悬浮窗

规格（基线 §5）：

| 属性 | 值 |
|---|---|
| 尺寸 | 520×420 |
| 尺寸范围 | 380×260 – 900×720 |
| 边框 | `frame: false`，自绘拖拽区 |
| `alwaysOnTop` | 默认 `true`（来自 `ui.floating.alwaysOnTop`，可被用户关闭） |
| `skipTaskbar` | **`false`**（任务栏可见，用户可感知） |
| 透明度 | 默认 0.92（来自 `ui.floating.opacity`），范围 0.6–1.0 |
| 路由 | `#/floating`（悬浮窗专用） |
| 标题 | `Interview Copilot 悬浮助手`（常显） |
| 关闭行为 | 隐藏，不销毁、不退出 |
| `Esc` | 隐藏悬浮窗（保留全局快捷键再次唤出） |

行为：

- 创建：主窗口创建后**懒创建**（首次 `toggle-floating` / `open-main` 之外的唤出时才创建），避免无谓内存占用；创建后复用，隐藏不销毁；
- 显示：`showInactive()` 或 `show()+focus()`？——`Ctrl+Shift+Space` 切换时 `show()` + `focus()`（用户主动唤出，需要聚焦输入）；`quick_send` 时 `show()` + `focus()` 并发送事件触发发送；
- 切换：`toggleFloating()` 的语义为 **可见→隐藏；隐藏→显示并聚焦**；返回 `{visible}` 表示切换后的状态；
- 拖拽：`FloatingLayout.vue` 顶部 36 px 为 `-webkit-app-region: drag`；按钮、输入框、滚动区为 `no-drag`；
- 置顶：`win.setAlwaysOnTop(enabled, 'floating')`；设置变更同时持久化到后端 `ui.floating.alwaysOnTop`（经主进程 `PUT /api/v1/settings`，见 §10.4 的同一写入路径原则）；
- 透明度：`win.setOpacity(opacity)`（Windows 支持）；设置变更持久化到 `ui.floating.opacity`；越界值拒绝（§7.3）；
- Esc 隐藏：主进程在悬浮窗 `webContents.on('before-input-event')` 中拦截 `key === 'Escape'` → `hide()`，避免依赖渲染层焦点状态；
- 关闭即隐藏：`win.on('close', e => { if (!isQuitting) { e.preventDefault(); win.hide(); } })`；
- 默认不启用鼠标穿透；**V0.3 TASK-092 起**仅允许通过用户显式开关（默认关闭、不持久化、`ignore:false` 可恢复）调用 `setIgnoreMouseEvents` 实现悬浮窗点击穿透（见 §7 的 `icp:window:set-ignore-mouse-events`；不用于隐藏/规避）。不设 `skipTaskbar:true`、不进入全屏、不设置 `setVisibleOnAllWorkspaces`（Windows 无意义且易与"幽灵窗口"混淆）。

> 设计补充：悬浮窗默认位置为主显示器 `workArea` 右下角、距边缘 24 px；首次创建时若 `window-state.json` 无记录则使用该位置，并立即持久化。悬浮窗最小化按钮不提供（避免"最小化后找不到"的感知问题），仅提供"隐藏"与"关闭即隐藏"。

### 8.3 多显示器与 DPI 适配

- Electron 的 `BrowserWindow` 边界、`screen` API 均使用 **DIP**（设备无关像素），Windows 缩放（125%/150%/200%）由 Chromium 自动处理；`window-state.json` 保存的也是 DIP，读写**不做**手工缩放换算；
- 恢复几何时校验可见性：

```ts
const bounds = saved.main;
const display = screen.getDisplayMatching(bounds);
const wa = display.workArea;
const visibleW = Math.max(0, Math.min(bounds.x + bounds.width, wa.x + wa.width) - Math.max(bounds.x, wa.x));
const visibleH = Math.max(0, Math.min(bounds.y + bounds.height, wa.y + wa.height) - Math.max(bounds.y, wa.y));
const visibleRatio = (visibleW * visibleH) / (bounds.width * bounds.height);
if (visibleRatio < 0.5) {
  // 居中到主显示器可用区域，并做尺寸收敛
}
```

- 尺寸收敛：恢复前 `width = clamp(width, minWidth, maxWidth)`、`height = clamp(height, minHeight, maxHeight)`；主窗口还需保证不小于 1024×680；
- 多显示器：监听 `screen.on('display-removed')` / `'display-metrics-changed'`，重新校验两个窗口的可见性；悬浮窗所在显示器被拔掉时移回主显示器右下角；
- 标题栏/拖拽区在 200% 缩放下仍然可点击（CSS 使用 DIP 单位，不使用物理像素）；
- 渲染层如需高 DPI 图标（如 Markdown 内的本地图片），使用 `window.devicePixelRatio` 仅在 canvas/图标生成的局部逻辑中，不影响窗口布局。

> 设计补充：不做"记住每台显示器各自的窗口位置"（V0.1 范围控制）；只保存一份全局几何，恢复时按当前显示器校验。窗口跨显示器拖动后按最终所在显示器校验。

### 8.4 `window-state.json`

位置：`<dataDir>\window-state.json`（基线 §4：与 `data/`、`logs/` 同级）。仅存**窗口几何**，业务设置一律在 `app_setting`（ADR-012）。

```json
{
  "version": 1,
  "main": { "x": 100, "y": 80, "width": 1280, "height": 820, "isMaximized": false },
  "floating": { "x": 1180, "y": 560, "width": 520, "height": 420 },
  "savedAt": "2026-11-30T09:25:51.123Z"
}
```

读写规则：

1. **读取**：`app.whenReady()` 前或创建窗口前读取；文件不存在 → 使用默认值；JSON 解析失败/字段类型非法/`version` 未知 → 备份为 `window-state.json.bak-<timestamp>` 并使用默认值，**不得**导致启动失败；
2. **写入**：`resize`/`move` 去抖 200 ms，`isMaximized` 变化立即写；退出前强制 flush；写入采用"临时文件 + `rename`"原子替换，避免半写损坏；
3. **字段**：`main` 存普通 bounds 与 `isMaximized`；最大化状态下只更新 `isMaximized`，不覆盖普通 bounds；
4. **悬浮窗**：隐藏/显示不写 `x/y`（拖拽的 `move` 事件才写）；
5. 文件权限：普通用户数据文件，不包含敏感信息（不含 token/Key），可以随用户数据目录保留。

### 8.5 窗口创建公共约束

两个窗口创建后必须立即执行：

```ts
applySecurityHardening(win);   // §12.2：setWindowOpenHandler / will-navigate / webview 拦截
```

并且：

- `show:false` + `ready-to-show` 再显示，避免白屏；
- 不启用 `setContentProtection`（§9）；
- 不设置 `transparent:true`（透明窗口在 Windows 上与置顶/拖拽组合不稳定，且与"用户可感知"原则冲突）；
- 不修改窗口的 `title` 为其他应用名或空白；
- 不在窗口上设置 `setAlwaysOnTop(true, 'screen-saver')`（仅悬浮窗使用 `'floating'` 层级，避免遮挡系统级 UI）；
- 窗口创建失败（如 GPU 进程异常）走 §15 的"渲染加载失败"分支。

---

## 9. 关键产品红线（工程落地）

基线 §0 的禁止项在 Electron 层落地为以下**硬约束**，任何 PR 违反即拒绝合入：

| 红线 | 工程禁令 | 检查方式 |
|---|---|---|
| 不得规避录屏/共享检测 | **禁止**任何位置调用 `win.setContentProtection(...)`（两个窗口都不允许）；禁止通过 `setAlwaysOnTop` + 透明/穿透组合制造"录屏不可见"效果 | `rg "setContentProtection" apps/desktop` 必须无结果 |
| 不得对录屏/共享隐藏窗口 | 禁止用 `setIgnoreMouseEvents` 隐藏/规避录屏或隐藏窗口（**唯一例外**：TASK-092 的用户显式、默认关闭、可恢复的悬浮窗点击穿透，见 §8.2 与 `icp:window:set-ignore-mouse-events`；不持久化、不得用于隐藏）、禁止 `setVisibleOnAllWorkspaces` 隐藏语义、禁止 `win.setSkipTaskbar(true)`（悬浮窗必须 `false`）、禁止隐藏主窗口进程（不写"无进程/无窗口"类逻辑） | 代码评审 + `rg "setSkipTaskbar\\s*\\(\\s*true" apps/desktop` 必须无结果 |
| 不得伪装窗口 | 窗口标题固定为 `Interview Copilot` / `Interview Copilot 悬浮助手`；`page-title-updated` 一律 `preventDefault()`；托盘图标、任务栏图标使用本项目图标；**禁止**随前台应用改名、换图标、伪装成会议/IDE/浏览器 | 代码评审 + 标题常量单测 |
| 窗口标题与图标常显 | 主窗口、悬浮窗均设置 `title` 与图标；悬浮窗 `skipTaskbar:false` 使任务栏可见；自绘标题栏常显产品名；悬浮窗内容区顶部常显"AI 辅助"标识 | 手工验收 + 截图比对 |
| 悬浮窗始终可被用户感知 | 不提供"幽灵模式"；透明度下限 0.6；`alwaysOnTop` 可被用户关闭；隐藏只能由用户主动操作（Esc/快捷键/关闭）；不得在后台自动隐藏或自动出现遮挡 | 设置页 + 手工验收 |
| 不注入其他进程 / 不模拟键鼠 | 不使用 `robotjs`/`nut.js` 等自动化依赖；不使用 `SendInput`；不注入其他进程 | 依赖清单评审 + `rg "nut\\.js\\|robotjs"` |
| 不隐蔽截屏/OCR | 不使用 `desktopCapturer`、`screen.capture`、OCR 依赖；不读取其他窗口内容 | 依赖清单评审 |
| 不隐藏 AI 使用痕迹 | 悬浮窗/主窗口常显产品名与"AI 辅助"标识；不提供"伪装人类作答"开关 | PRD 评审 + UI 验收 |

代码评审检查命令（写入 PR 模板）：

```powershell
rg -n "setContentProtection|setVisibleOnAllWorkspaces|desktopCapturer|robotjs|nut\.js|SendInput" apps/desktop
# 期望：无输出；setIgnoreMouseEvents 单独核对：仅允许 TASK-092 点击穿透链路（floating-window.ts / ipc/window.ts / preload/index.ts / shared/ipc.ts / FloatingSettings.vue 与对应测试），不得用于隐藏/规避录屏
```

补充说明：

- `alwaysOnTop` 本身是正常的用户可控能力（基线 §5 悬浮窗要求），不属于"隐藏"；关键是**不可关闭的隐身**与**自动遮挡**被禁止；
- 托盘"隐藏主窗口"是用户主动行为且悬浮窗/托盘仍可见，不违反"始终可被用户感知"；
- 关闭主窗口到托盘时，任务栏与托盘图标持续存在，用户可恢复窗口；
- 若未来引入任何窗口可见性相关能力，必须先过 SECURITY.md 与本文 §9 的评审。

---

## 10. 全局快捷键

### 10.1 默认值

| 动作（`action`） | 默认 accelerator | Windows 实际按键 | 行为 |
|---|---|---|---|
| `toggle_floating` | `CommandOrControl+Shift+Space` | `Ctrl+Shift+Space` | 切换悬浮窗显示/隐藏（隐藏→显示并聚焦） |
| `quick_send` | `CommandOrControl+Shift+Enter` | `Ctrl+Shift+Enter` | 显示并聚焦悬浮窗，发送当前问题（快捷提问） |

默认值同时登记在 `app_setting`（基线 §6.2）：`ui.shortcut.toggleFloating=CommandOrControl+Shift+Space`、`ui.shortcut.quickSend=CommandOrControl+Shift+Enter`。Windows 下 `CommandOrControl` 解析为 `Ctrl`。

### 10.2 注册时机

- 时序：**后端 READY → 创建主窗口 → 注册全局快捷键 → 创建托盘**（基线 §4 的启动顺序）；
- 注册前通过 `backend-client` 读取 `GET /api/v1/settings` 获取用户自定义值；读取失败或值为空时使用默认值；
- 使用 `globalShortcut.register(accelerator, handler)`；对每个动作记录 `registered` 布尔值；
- `quick_send` 的 handler：若悬浮窗未创建则创建，`show()+focus()`，在 `did-finish-load` 后发送 `icp:event:shortcut-triggered {action:'quick_send'}`；悬浮窗渲染层收到后聚焦输入框并触发发送；
- `toggle_floating` 的 handler：调用与 `icp:window:toggle-floating` 相同的内部函数（**不**经 IPC 自调用），保持单一实现；
- 注册失败（返回 `false`）不阻塞启动；主窗口设置页展示"未生效"。

> 设计补充：快捷键注册放在主窗口创建之后而非 `whenReady()` 立即注册，原因：需要先读取后端设置，且避免启动画面阶段用户误触；若后端 READY 后设置读取超时（3 s），先用默认值注册，设置页后续可修正。

### 10.3 冲突检测与 UI 反馈

- `globalShortcut.register` 返回 `false` 即为冲突（被其他程序或系统占用）；
- `registered:false` 的动作在设置页显示红色标记与文案："快捷键被占用，未生效，请更换"；
- 冲突检测只在注册/更新时做；运行期若被其他程序抢占（Windows 一般不发生），V0.1 不轮询检测（避免噪音）；
- 设置页"快捷键"区域展示：动作名、当前 accelerator（`Ctrl+Shift+Space` 形式）、状态（已生效 / 未生效-冲突）、"修改"按钮；
- 修改时若新值与旧值相同，直接返回成功；若新值与另一个动作冲突（同应用内），返回 `{ok:false, conflict:'与"发送"快捷键重复'}`。

### 10.4 设置页修改流程

```text
设置页点击"修改" → 进入录制态（按钮显示"请按下组合键…"）
  → 捕获 keydown（必须包含 Ctrl/Alt/Shift/Win 至少一个修饰键 + 一个主键）
  → 规范化为 Electron accelerator（Ctrl → CommandOrControl；空格 → Space；回车 → Enter）
  → 调用 window.icp.shortcut.update({action, accelerator})
  → 主进程：
      1) 校验 accelerator 合法性
      2) 尝试 register 新快捷键
      3) 成功：unregister 旧快捷键；PUT /api/v1/settings 持久化（{items:{ui.shortcut.xxx: accelerator}}）
      4) 失败：回滚（保持旧快捷键注册），返回 {ok:false, conflict}
  → 渲染层：
      · 成功：Toast "快捷键已更新"；重新调用 list() 刷新状态
      · 失败：Toast 显示 conflict；输入框恢复原值
```

规则：

- 持久化只经主进程：`icp:shortcut:update` handler 内完成"注册 → 持久化"，保证"内存注册状态"与"后端设置"一致；渲染层不直接 `PUT /settings`（避免两处写入竞争）；
- 持久化失败（后端不可用）→ 回滚注册并返回 `{ok:false, conflict:'设置保存失败，请稍后重试'}`；
- 不允许注册空 accelerator、单独修饰键、无修饰键的功能键（如单独的 `F5`，避免与系统/应用冲突）；
- 恢复默认值按钮：`Ctrl+Shift+Space` / `Ctrl+Shift+Enter`，走同一 update 流程。

### 10.5 退出清理

- `before-quit`/`will-quit` 中调用 `globalShortcut.unregisterAll()`；
- Electron 退出时会自动注销，但显式调用保证异常路径与测试环境（多次 `ready`）不残留；
- 退出流程中先注销快捷键再销毁托盘，避免用户看到托盘但快捷键已失效的中间态（V0.1 顺序：停止后端 → 注销快捷键 → 销毁托盘 → 退出）。

---

## 11. 系统托盘

- 创建时机：主窗口创建、快捷键注册之后（基线启动顺序最后一步）；
- 图标：`apps/desktop/resources/tray.png`（经 electron-vite `?asset` 导入，打包进 `out/main`）；
- tooltip：`Interview Copilot`；
- 菜单项：

| 菜单项 | 行为 |
|---|---|
| 显示主窗口 | 主窗口 `show()` + `focus()`（最小化则 `restore()`） |
| 显示/隐藏悬浮窗 | 与 `toggle_floating` 相同的内部函数；菜单项文案随可见性动态更新 |
| 打开数据目录 | `shell.openPath(dataDir)`（不是 `shell.openExternal`；只打开本地目录） |
| 分隔线 | — |
| 退出 | `app.quit()`，走 §6 完整退出流程（含 `admin/shutdown` 与残留清理） |

- 单击行为：左键单击 → 显示并聚焦主窗口（与"显示主窗口"一致）；右键 → 上下文菜单；双击与单击行为一致（不额外处理）；
- 托盘菜单中的"退出"是 V0.1 唯一的正式退出入口（主窗口关闭是隐藏）；设置页不提供第二退出入口，避免语义重复；
- `tray.enabled=false`：不创建托盘；此时主窗口关闭即 `app.quit()`（§6.2）；
- 托盘图标不随状态变化（不显示"录音中"等误导状态）；不提供"对录屏隐藏"类菜单项；
- 退出时 `tray.destroy()`；托盘对象保持模块级单例，禁止重复创建（二次调用先 `destroy` 旧的）。

> 设计补充：`tray.png` 建议 16×16 / 32×32 多尺寸 ICO/PNG 由系统缩放；V0.1 只提供单尺寸 PNG，Windows 任务栏缩放下可能略糊，列入视觉优化项（不阻塞功能）。

---

## 12. 安全配置

### 12.1 `BrowserWindow` webPreferences 全量

```ts
// apps/desktop/electron/main/windows/web-preferences.ts（示意）
import { app } from 'electron';
import path from 'node:path';

export function createWebPreferences(): Electron.WebPreferences {
  return {
    preload: path.join(__dirname, '../preload/index.js'),
    contextIsolation: true,
    nodeIntegration: false,
    nodeIntegrationInWorker: false,
    nodeIntegrationInSubFrames: false,
    sandbox: true,
    webviewTag: false,
    webSecurity: true,
    allowRunningInsecureContent: false,
    experimentalFeatures: false,
    spellcheck: false,
    devTools: !app.isPackaged,
    backgroundThrottling: false, // 悬浮窗隐藏后再次显示需即时渲染，避免节流导致首帧延迟
  };
}
```

说明：

- `backgroundThrottling:false` 仅用于保证悬浮窗隐藏/失焦时定时器与状态渲染不被节流；不涉及后台截屏等能力；
- `devTools:false`（生产）防止用户/恶意页面打开调试器读取内存中的 token；开发模式保留；
- `preload` 路径必须以 `__dirname` 解析，不使用相对 cwd 的路径；
- 禁止在 `webPreferences` 中出现 `enableRemoteModule`（Electron 45 无此选项，遗留配置会被静态检查拦截）；
- 所有窗口（主窗口、悬浮窗、启动画面）必须使用同一份安全参数，启动画面额外关闭 `devTools`。

### 12.2 新窗口与导航拦截

```ts
// electron/main/security/navigation.ts（示意）
import { BrowserWindow, shell } from 'electron';

export function applySecurityHardening(win: BrowserWindow): void {
  // 1) 禁止任何 window.open / target=_blank 创建新窗口
  win.webContents.setWindowOpenHandler(() => ({ action: 'deny' }));

  // 2) 拦截窗口内导航，只允许应用自身页面
  win.webContents.on('will-navigate', (event, url) => {
    if (!isAppUrl(url)) {
      event.preventDefault();
      if (isExternalUrlAllowed(url)) void shell.openExternal(url);
    }
  });

  // 3) 禁止 webview 附加
  win.webContents.on('will-attach-webview', (event) => event.preventDefault());
}

function isAppUrl(raw: string): boolean {
  const devOrigin = process.env.ELECTRON_RENDERER_URL ?? '';
  if (devOrigin && raw.startsWith(devOrigin)) return true;
  return raw.startsWith('file://') && raw.includes('/out/renderer/index.html');
}
```

- `setWindowOpenHandler` **一律 deny**，不返回 `{action:'allow'}`；若 URL 通过 §12.3 白名单，deny 的同时 `shell.openExternal(url)`，否则静默拒绝并记录 debug 日志；
- `will-navigate` 只放行应用自身 origin（dev server 或本地 `index.html`）；同页 hash 变化（`#/history`）不触发 `will-navigate`，无需特殊处理；
- 对 `webContents.on('will-redirect')` 采用同一判定（防止重定向绕过）；
- 禁止 `win.loadURL('http://…')` 加载外部页面（生产只允许本地文件）。

### 12.3 外链允许列表

```ts
// electron/main/security/navigation.ts
export function isExternalUrlAllowed(raw: string): boolean {
  try {
    const url = new URL(raw);
    // 仅 http / https（基线：仅 http/https 且非 file）
    if (url.protocol !== 'http:' && url.protocol !== 'https:') return false;
    // 不把本地回环地址交给系统浏览器：避免本地 API 出现在外部浏览器上下文
    if (url.hostname === '127.0.0.1' || url.hostname === 'localhost') return false;
    return true;
  } catch {
    return false;
  }
}
```

- `icp:app:open-external` 与导航拦截共用该函数，保证行为一致；
- 明确拒绝：`file:`、`javascript:`、`data:`、`about:`、`ms-*:`、`shell:`、无协议字符串、非法 URL；
- 不维护域名白名单（V0.1 的"关于"页可能链接到文档站/GitHub，域名会变化；协议白名单已满足基线要求）；
- 打开外链前不弹二次确认（低风险）；但**禁止**在未捕获异常的情况下直接把 AI 输出中的 URL 交给 `shell.openExternal`——Markdown 外链必须先经渲染层二次确认（基线 §9.6）。

> 设计补充：对回环地址的额外拒绝是基线"仅 http/https 且非 file"的**子集收紧**（不扩权）。若未来"关于"页需要打开本地帮助文件，改用 `shell.openPath` 并显式校验路径在应用安装目录内。

### 12.4 CSP 注入（生产/开发差异，实际 header 字符串）

实现位置：`electron/main/security/csp.ts`，在 `app.whenReady()` 后、任何窗口加载前调用一次：

```ts
import { app, session } from 'electron';

const CSP_PROD =
  "default-src 'self'; script-src 'self'; style-src 'self' 'unsafe-inline'; " +
  "img-src 'self' data:; font-src 'self' data:; connect-src 'self' http://127.0.0.1:*; " +
  "object-src 'none'; frame-src 'none'; base-uri 'none'";

const CSP_DEV =
  "default-src 'self'; script-src 'self'; style-src 'self' 'unsafe-inline'; " +
  "img-src 'self' data:; font-src 'self' data:; " +
  "connect-src 'self' http://127.0.0.1:* http://localhost:5173 ws://localhost:5173; " +
  "object-src 'none'; frame-src 'none'; base-uri 'none'";

export function installCsp(): void {
  const policy = app.isPackaged ? CSP_PROD : CSP_DEV;
  session.defaultSession.webRequest.onHeadersReceived((details, callback) => {
    callback({
      responseHeaders: {
        ...details.responseHeaders,
        'Content-Security-Policy': [policy],
      },
    });
  });
}
```

生产 header 字符串展开（与基线 §9.5 **逐字一致**）：

```text
default-src 'self'; script-src 'self'; style-src 'self' 'unsafe-inline'; img-src 'self' data:; font-src 'self' data:; connect-src 'self' http://127.0.0.1:*; object-src 'none'; frame-src 'none'; base-uri 'none'
```

开发 header 字符串展开（只放宽 `connect-src` 以支持 Vite HMR，**不**引入远程脚本）：

```text
default-src 'self'; script-src 'self'; style-src 'self' 'unsafe-inline'; img-src 'self' data:; font-src 'self' data:; connect-src 'self' http://127.0.0.1:* http://localhost:5173 ws://localhost:5173; object-src 'none'; frame-src 'none'; base-uri 'none'
```

要点：

- 生产 `script-src 'self'`，**无** `unsafe-inline`、**无** `unsafe-eval`、**无**远程域名；
- `style-src` 保留 `'unsafe-inline'`：Element Plus 与 Vue 的运行时行内样式需要；这是基线给定的宽松项，不扩大 `script-src`；
- `connect-src` 生产仅放行 `'self'` 与 `http://127.0.0.1:*`（本地后端端口可变）；开发额外放行 Vite dev server 的 HTTP/WS origin；不使用 `*`；
- 开发 allowlist 与 SECURITY 的开发 CORS 白名单**逐字一致**：仅 `http://localhost:5173` 与 `ws://localhost:5173`；不额外放行 `127.0.0.1` 的 5173 端口变体（若 dev server 需要以该地址呈现，必须 SECURITY 与本文同步修改，不允许单方面放行）；
- `img-src 'self' data:`：不渲染远程图片（基线 §9.6 Markdown 图片默认转链接），因此无需放行 `https:`；
- 注入对象为 `session.defaultSession`，两个窗口共用；启动画面 `file://` 不经过 HTTP 头注入，其内容为无脚本静态 HTML，风险可接受；
- 生产环境若发现第三方库需要 `unsafe-eval`，**不得**直接放宽，必须先评估替代实现。

### 12.5 其它加固

- `session.defaultSession.setPermissionRequestHandler((_wc, _permission, callback) => callback(false))`：拒绝摄像头、麦克风、通知、剪贴板读取等所有权限请求（V0.1 不需要）；
- `app.on('web-contents-created', (_e, wc) => applySecurityHardeningToWebContents(wc))`：兜底覆盖未来新增窗口（如 DevTools 窗口不加载应用页面，无需特殊处理）；
- 禁用 `--disable-web-security`、`--allow-running-insecure-content` 等危险命令行开关；不在 `app.commandLine.appendSwitch` 中加入放宽安全的参数；
- 生产不启用 `ELECTRON_ENABLE_LOGGING`（避免 Chromium 日志泄漏页面数据到控制台文件）；
- 生产构建按 SECURITY §3.3 的建议配置 electron-builder fuses（关闭 `RunAsNode`、`EnableNodeCliInspectArguments`、`EnableNodeOptionsEnvironmentVariable`，启用 `OnlyLoadAppFromAsar`；V0.1 为建议项，与 DEPLOYMENT 同步），生产安装包不暴露主进程 Node inspector 与渲染进程远程调试协议；调试协议仅限开发构建（§16.1）；
- 令牌、Key、提示词不写入 `main.log`；日志脱敏规则见 SECURITY.md。

---

## 13. 开发/生产差异

| 维度 | 开发（`app.isPackaged === false`） | 生产（安装包） |
|---|---|---|
| 启动方式 | `npm run dev`（根脚本；先 `mvn -DskipTests package` 构建 jar，再 `electron-vite dev`） | 双击 `Interview Copilot.exe` |
| 渲染层加载 | `process.env.ELECTRON_RENDERER_URL`（electron-vite dev server，默认 `http://localhost:5173`） | `path.join(__dirname, '../renderer/index.html')`（`out/renderer/index.html`，asar 内） |
| HMR | 支持 | 不支持 |
| Java 路径 | 系统 `java`（`%JAVA_HOME%` 或 PATH）；`ICP_JAVA_BIN` 可覆盖 | `resources/runtime/bin/java.exe` |
| jar 路径 | `apps/server/target/interview-copilot-server-0.1.0.jar` | `resources/server/app.jar` |
| 数据目录 | `%APPDATA%\InterviewCopilot-dev` | `%APPDATA%\InterviewCopilot` |
| `ICP_ENV` | `dev` | `prod` |
| CSP `connect-src` | `http://localhost:5173` + `ws://localhost:5173`（§12.4 `CSP_DEV`） | 仅 `http://127.0.0.1:*`（§12.4 `CSP_PROD`） |
| DevTools | 可用（`devTools:true`；`F12` 打开，开发模式默认打开主窗口 DevTools 可配） | 禁用（`devTools:false`） |
| 日志级别 | `debug`（electron-log） | `info`（默认），排障时可临时调高 |
| asar | 不涉及 | `asar:true` |
| 窗口图标 | `resources/icon.png`（`?asset`） | exe 内嵌图标（electron-builder `win.icon`） |
| 失败提示 | 控制台 + 原生对话框 | 原生对话框 + 日志 |

实现判定：

```ts
const isDev = !app.isPackaged;
const env = isDev ? 'dev' : 'prod';
const dataDir = path.join(app.getPath('appData'), isDev ? 'InterviewCopilot-dev' : 'InterviewCopilot');
app.setPath('userData', dataDir);
```

加载渲染层：

```ts
if (isDev) {
  await win.loadURL(`${process.env.ELECTRON_RENDERER_URL}/#/`);
} else {
  await win.loadFile(path.join(__dirname, '../renderer/index.html'), { hash: '/' });
}
```

悬浮窗同理，hash 为 `/floating`。

> 设计补充：`electron-vite dev` 通过 `ELECTRON_RENDERER_URL` 注入 dev server 地址，这是 electron-vite 的约定；若该变量为空（例如手工以 `electron .` 启动），主进程应报错退出并提示"请使用 npm run dev"，而不是回退加载空页面。锚点：`ELECTRON_RENDERER_URL` 仅用于开发，生产代码路径不得读取它。

---

## 14. 打包配置

### 14.1 `apps/desktop/electron-builder.yml` 完整示例

```yaml
# ===== 基本信息（基线 §11）=====
appId: com.interviewcopilot.desktop
productName: Interview Copilot
artifactName: InterviewCopilot-${version}-${arch}-setup.${ext}
copyright: Copyright © 2026 Interview Copilot

directories:
  output: ../../dist
  buildResources: resources

# ===== 打包内容：仅 out/**（基线 §11）=====
files:
  - out/**

# ===== 主进程/预加载/渲染层进 asar；asar 外为日志与数据目录 =====
asar: true

# ===== 运行时资源映射（基线 §11）=====
extraResources:
  - from: ../server/target/interview-copilot-server-0.1.0.jar
    to: server/app.jar
  - from: ../../build/jre
    to: runtime

# ===== Windows / NSIS（基线 §11）=====
win:
  target:
    - target: nsis
      arch:
        - x64
  icon: resources/icon.ico
  requestedExecutionLevel: asInvoker
  # V0.1 不签名（ADR-011）；SmartScreen 提示属预期
  signAndEditExecutable: false

nsis:
  oneClick: false                          # 非一键安装
  perMachine: false                        # 按用户安装，无需管理员
  allowToChangeInstallationDirectory: true # 允许改安装目录
  createDesktopShortcut: true              # 桌面快捷方式（可见产品名）
  createStartMenuShortcut: true            # 开始菜单快捷方式
  shortcutName: Interview Copilot
  deleteAppDataOnUninstall: false          # 卸载保留用户数据（基线 §9.10）
  runAfterFinish: true
  installerLanguages:
    - zh_CN
```

说明：

- `artifactName` 必须逐字使用 `InterviewCopilot-${version}-${arch}-setup.${ext}`（基线 §11）；
- `files` 仅 `out/**`：源码、`node_modules`（无运行时依赖）、`resources/` 不进入 asar；图标经 `?asset` 进入 `out/main`，`icon.ico` 由 electron-builder 从 `buildResources` 读取；
- `extraResources` 把 jar 映射为 `server/app.jar`、JRE 映射为 `runtime/**`，运行时路径与 §5.1 一致；
- `asar:true`：`out/main`、`out/preload`、`out/renderer` 进 `app.asar`；`resources/server`、`resources/runtime` 在 asar 外；日志与数据目录在用户数据目录，**永远不在 asar 内**（asar 只读）；
- `signAndEditExecutable:false` 应对 `winCodeSign` 下载/符号链接失败；若能启用 Windows 开发者模式，优先去掉该字段以获得图标/版本资源（基线 §11）；
- V0.1 不配置 `publish`（无自动更新，基线 §0/§9.10）；
- `perMachine:false` 时安装目录默认 `%LOCALAPPDATA%\Programs\Interview Copilot`，数据仍在 `%APPDATA%\InterviewCopilot`，卸载保留。

> 设计补充：`directories.output` 指仓库根 `dist/`（gitignore），由 `scripts/build-installer.ps1` 调用 electron-builder；`extraResources` 的源路径相对 `apps/desktop`（electron-builder 项目目录）解析。若 TASK-012 实测路径解析不同，以实测为准并回填本文。

### 14.2 安装包结构（预期）

```text
Interview Copilot 0.1.0（按用户安装）
├─ Interview Copilot.exe
├─ resources/
│  ├─ app.asar                 # out/main + out/preload + out/renderer
│  ├─ server/app.jar           # extraResources
│  └─ runtime/
│     ├─ bin/java.exe          # jlink 裁剪运行时
│     └─ ...                   # 模块文件
├─ locales/
├─ Uninstall Interview Copilot.exe
└─ （无自动更新组件）
```

用户数据（不在安装目录，卸载保留）：

```text
%APPDATA%\InterviewCopilot\
├─ data\interview-copilot.db
├─ logs\main.log / server.log
└─ window-state.json
```

### 14.3 未签名说明

- V0.1 不签名（ADR-011）：首次运行 Windows SmartScreen 显示"Windows 已保护你的电脑"属**预期**；DEPLOYMENT.md 必须写明绕过步骤与本机校验方式（文件哈希/来源校验），不得引导用户关闭系统安全策略；
- 若签名流程失败（`winCodeSign` 下载失败、符号链接权限不足）：优先启用 Windows 开发者模式后重试；否则使用 `--config.win.signAndEditExecutable=false` 并接受图标/版本资源限制；
- 未签名不影响功能，但影响"安装包完整性"信任链；V0.1 通过 `scripts/verify.ps1` 做本机文件哈希校验；
- 版本号三处一致：根 `package.json`、`apps/desktop/package.json`、`apps/server/pom.xml`（均为 `0.1.0`），打包前由 `scripts/verify.ps1` 检查。

---

## 15. 错误处理与用户提示矩阵

统一原则：

1. 用户可见提示用**中文**、说清"发生了什么 + 下一步"，不展示堆栈；
2. 技术细节写日志（`main.log` / `server.log`），提示框提供"打开日志目录"；
3. 不把 Java 上游错误原文（可能含敏感信息）透传给渲染层；错误码与中文映射见 SECURITY.md/API.md；
4. 可恢复错误（快捷键冲突、外链被拒）用内联提示/Toast；不可恢复错误（启动失败、多次崩溃）用原生对话框；
5. 所有错误路径都不得留下 Java 子进程、端口监听、快捷键注册。

| 场景 | 触发/检测 | 用户提示 | 处理 | 日志 |
|---|---|---|---|---|
| Java 可执行文件缺失 | `spawn` error `ENOENT` | 对话框："本地服务启动失败：找不到 Java 运行时。" | [重试] [打开日志目录] [退出]；清理启动画面 | `main.log` 记录 javaBin 路径 |
| jar 缺失 | 启动前 `existsSync` | 对话框："本地服务启动失败：缺少 server/app.jar。" | [打开日志目录] [退出] | 记录 jarPath |
| 端口全部占用 | 18765–18774 探测失败 | 对话框："端口 18765–18774 均被占用，请关闭占用程序后重试。" | [重试] [打开日志目录] [退出] | 记录每个端口的失败原因 |
| 健康检查超时 | 45 s 未 READY | 对话框："本地服务启动超时（45 秒），请查看日志。" | 终止 Java；[重试] [打开日志目录] [退出] | `main.log` + `server.log` |
| Java 启动即退出 | READY 前 `exit` | 对话框："本地服务已退出（code=…）。" | 同上 | 记录 exit code/signal |
| 数据库迁移失败 | `/health` 返回 500 或 Java 以 `DB_MIGRATION_FAILED` 退出 | 对话框："数据库迁移失败，应用无法启动。请打开日志目录查看 server.log。" | [打开日志目录] [退出]；不自动重试 | `server.log` 含 Flyway 错误 |
| READY 后崩溃 | `exit` 且未主动停止 | 首次异常退出即弹窗："本地服务异常退出，正在自动重启（第 N/3 次）"[知道了] [打开日志目录]；重启期间状态条显示进度 | 2/5/10 s 退避重启；3 次**连续**失败后对话框"本地服务多次启动失败" [打开日志目录] [退出]；稳定运行 30 s 计数清零 | 记录每次退出码与重启次数 |
| 渲染层加载失败 | `did-fail-load` | 窗口内本地错误页："界面加载失败" + 按钮 | 自动重试一次；仍失败弹对话框 [重试] [打开日志目录] [退出] | 记录错误码/URL |
| 渲染进程崩溃 | `render-process-gone` | 静默恢复：`webContents.reload()` 一次 | 仍崩溃 → 对话框 [重新加载] [退出] | 记录 reason |
| 主窗口隐藏/最小化后二次启动 | `second-instance` | 无提示 | 聚焦/恢复主窗口 | — |
| 快捷键注册冲突 | `globalShortcut.register` 返回 false | 设置页内联："快捷键被占用，未生效" | 不阻塞启动；用户可修改 | warn |
| 快捷键更新冲突 | `icp:shortcut:update` 返回 `{ok:false, conflict}` | Toast 显示 conflict | 保持旧快捷键 | warn |
| 外链协议不允许 | `openExternal` 白名单 | Toast："仅支持 http/https 链接" | 不打开 | debug |
| 剪贴板写入失败 | Electron clipboard 抛错/`{ok:false}` | Toast："复制失败，请手动复制" | 渲染层降级 `navigator.clipboard`，再失败提示 | warn |
| 数据目录不可写 | mkdir/写入测试失败 | 对话框："无法写入数据目录，请检查权限或磁盘空间。" | [打开数据目录] [退出] | error |
| 退出时 shutdown 无响应 | 5 s 未退出 | 无提示（正常退出体验） | `taskkill /PID /T /F` | warn 记录强制结束 |
| 设置保存失败 | `PUT /settings` 非 2xx | Toast："设置保存失败，请稍后重试" | 保留原值 | error（脱敏） |

对话框统一使用 `dialog.showMessageBox(mainWindow ?? undefined, { type, title, message, detail, buttons, defaultId, cancelId, noLink:true })`；`detail` 中只放路径与错误码，不放令牌/Key。

---

## 16. 调试技巧

### 16.1 主进程/渲染层调试（仅开发构建）

- 调试协议**只在开发构建可用**（`app.isPackaged === false`）；**生产安装包强制禁用** Node inspector 与 Chromium 远程调试协议（主进程与渲染进程均不可开启），生产文档与排障指引中不给出任何开启方式。
- 生产构建的加固按 SECURITY §3.3 的建议配置 electron-builder fuses：关闭 `RunAsNode`、`EnableNodeCliInspectArguments`、`EnableNodeOptionsEnvironmentVariable`，启用 `OnlyLoadAppFromAsar`（V0.1 为建议项，落地时与 DEPLOYMENT 同步）；生产排障只使用 §16.2 的日志与"打开日志目录"。
- 开发主进程：`electron-vite dev` 支持 `--inspect` 透传（electron-vite 6.x），例如 `npx electron-vite dev --inspect=9229`；无该参数时可在 dev 启动脚本给 Electron 传 `--inspect=9229`（Electron 原生支持 Node inspector）。
- 开发渲染层：仅开发构建可加 `--remote-debugging-port=9222`（Chromium 开关），浏览器打开 `http://127.0.0.1:9222` 选择窗口调试；开发模式下主窗口默认可用 F12 / `Ctrl+Shift+I` 打开 DevTools。
- VS Code `launch.json`（仅用于开发构建）：

```json
{
  "version": "0.2.0",
  "configurations": [
    {
      "name": "Attach Electron Main",
      "type": "node",
      "request": "attach",
      "port": 9229,
      "restart": false
    },
    {
      "name": "Attach Renderer (Chrome)",
      "type": "chrome",
      "request": "attach",
      "port": 9222,
      "webRoot": "${workspaceFolder}/apps/desktop/src"
    }
  ]
}
```

- 若确需排查生产构建中的问题：使用日志（§16.2）与崩溃转储，或由负责人显式授权构建一个**调试构建**（仅 dev/内部构建可启用调试协议），该构建不得作为发布产物分发，排障结束后销毁；生产安装包本身不保留任何调试协议入口。

### 16.2 日志位置

| 日志 | 路径 | 用途 |
|---|---|---|
| 主进程日志 | `%APPDATA%\InterviewCopilot\logs\main.log`（dev：`InterviewCopilot-dev`） | 启动/退出/窗口/IPC/快捷键/崩溃恢复；electron-log 格式（时间、级别、进程） |
| Java 日志 | `<dataDir>\logs\server.log` | Java stdout/stderr；健康检查失败、Flyway 错误、SSE 异常 |
| 渲染层控制台 | DevTools Console（开发）/ `main.log` 中的 `render-process-gone` 记录 | 前端错误 |

排查顺序：`main.log` 搜 `[backend]`、`[ipc]`、`[window]` 前缀 → `server.log` 找 Java 启动栈 → 检查端口与进程残留（§5.6）→ 检查 CSP 报错（DevTools Console 的 `Content Security Policy` 关键字）。

### 16.3 模拟后端失败

| 目标 | 方法 |
|---|---|
| Java 可执行文件缺失 | `$env:ICP_JAVA_BIN='C:\nonexistent\java.exe'; npm run dev` |
| jar 缺失 | 重命名 `apps/server/target/interview-copilot-server-0.1.0.jar` 后启动 |
| 端口耗尽 | PowerShell 占满 18765–18774：`18765..18774 \| ForEach-Object { $l = [System.Net.Sockets.TcpListener]::new([System.Net.IPAddress]::Loopback, $_); $l.Start(); $listeners += $l }`（脚本内保留引用，勿被 GC） |
| 启动超时 | 在 `health.ts` 临时把 45 s 改小（本地调试分支，禁止提交）；或拖慢 Java 启动（如加 `-agentlib:…`，仅本地） |
| 迁移失败 | 用只读权限运行、或故意在 `db/migration` 放一条非法 SQL（仅本地临时改动，禁止提交） |
| 运行中崩溃 | 应用启动后 `Get-Process -Name java \| Where-Object { $_.Path -like '*runtime*' } \| Stop-Process -Force`，观察 3 次退避重启与最终提示 |
| 健康检查返回非 UP | 临时用本地桩（如 PowerShell `HttpListener`）监听选定端口返回 `{"status":"DOWN"}`，观察轮询超时 |
| 渲染加载失败 | `npm run dev` 时先停掉 Vite（或改 `ELECTRON_RENDERER_URL` 指向不可用端口），观察 `did-fail-load` 后的错误页/重试 |
| 快捷键冲突 | 用其他程序占用 `Ctrl+Shift+Space`，观察设置页"未生效"标记 |
| 数据目录不可写 | 将 `%APPDATA%\InterviewCopilot-dev` 设为只读（`attrib +R`）后启动 |
| IPC 校验 | **开发构建** DevTools Console 调 `await window.icp.window.setOpacity({opacity: 0.1})`，应抛错；`await window.icp.app.getInfo()` 应返回结构 |

注意：以上"临时改动"仅限本地调试，**禁止**提交到仓库；模拟脚本不写入交付文档以外的文件（本仓库除 docs 外为空，脚本在 TASK-013 落地）。

### 16.4 其他技巧

- 用 `electron-log` 的 `log.error` 输出错误对象（自动带堆栈），避免 `console.log(obj)`；
- IPC 排查：在 `ipc/index.ts` 的注册包装器中 debug 日志记录通道名与耗时（不记录 token/文本）；
- 启动顺序排查：在 `main.log` 打点 `startup:begin`、`port:selected`、`java:spawn`、`health:ready`、`window:shown`、`tray:ready`，用时间差定位慢点；
- `window-state.json` 排障：删除该文件后重启应回到默认 1280×820 居中；损坏文件应触发 `.bak` 备份；
- 验证无残留：退出后执行 §5.6 的命令；
- 验证单实例：启动后再次双击 exe，应只聚焦已有窗口、不出现第二个进程（`Get-Process -Name "Interview Copilot"` 计数为 1）。

---

## 17. 验收自检清单

### 17.1 进程模型与安全

- [ ] 主进程、preload、渲染进程职责与 §2.1 一致；V0.1 未创建 `utilityProcess`。
- [ ] 两个窗口的 `webPreferences` 均包含 `contextIsolation:true`、`nodeIntegration:false`、`sandbox:true`、`webviewTag:false`、`webSecurity:true`。
- [ ] preload 仅暴露 §7 表内方法；`rg "ipcRenderer" apps/desktop/electron/preload` 无直接暴露。
- [ ] `rg "setContentProtection|setVisibleOnAllWorkspaces|desktopCapturer|robotjs|nut\\.js" apps/desktop` 无结果；`setIgnoreMouseEvents` 仅出现在 TASK-092 的默认关闭、用户可控、可恢复的点击穿透链路，未用于隐藏或规避录屏。
- [ ] 生产 `devTools:false`、不提供调试协议入口（fuses 按 SECURITY §3.3 建议配置，§12.5、§16.1）；CSP 注入为 §12.4 的 `CSP_PROD` 字符串。
- [ ] `setWindowOpenHandler` 一律 deny；`will-navigate` 仅放行应用自身 origin；外链仅 http/https 且拒绝回环。
- [ ] 权限请求全部拒绝；未使用危险命令行开关。

### 17.2 启动与后端托管

- [ ] 启动顺序为：单实例锁 → 数据目录 → 端口 18765–18774 → 32B 令牌 → spawn Java → `/api/v1/health` 250 ms/45 s → 主窗口 → 快捷键 → 托盘。
- [ ] 环境变量恰为 `ICP_DATA_DIR`、`ICP_PORT`、`ICP_LOCAL_TOKEN`、`ICP_LOG_DIR`、`ICP_ENV`；令牌不进 argv、不落盘。
- [ ] 生产使用 `resources/runtime/bin/java.exe` + `resources/server/app.jar`；开发使用 `JAVA_HOME`/PATH + `apps/server/target/interview-copilot-server-0.1.0.jar`；`ICP_JAVA_BIN` 可覆盖。
- [ ] `server.log` 收到 Java stdout/stderr；启动横幅与退出码写入。
- [ ] READY 后异常退出：主进程首次即弹窗提示，自动重启最多 3 次（连续失败计数、稳定运行 30 s 后清零，2/5/10 s 退避）；3 次连续失败后弹窗并提供"打开日志目录"。
- [ ] 退出流程为 `admin/shutdown` → 5 s → `taskkill /PID <pid> /T /F`；退出后端口、java、主进程均无残留（§5.6 命令为空）。
- [ ] 启动失败分支（Java 缺失、jar 缺失、端口耗尽、超时、迁移失败）均有中文提示与日志。

### 17.3 IPC

- [ ] 通道表与基线 §5 逐字一致，未新增通道。
- [ ] `window.icp` 类型与 §7.2 一致；事件订阅方法名统一为 `onStatus`，与 SECURITY/DEVELOPMENT 一致，且返回退订函数。
- [ ] 参数校验覆盖 §7.3 全部规则；非法参数抛错、冲突返回 `{ok:false, conflict}`。
- [ ] handler 校验 sender；`ipcMain.handle` 注册，无 `ipcMain.on` 手动回包。
- [ ] 事件不携带 token/Key/提示词；订阅只建立一次并可退订。

### 17.4 窗口与快捷键、托盘

- [ ] 主窗口 1280×820、最小 1024×680、frameless、自绘标题栏；关闭为隐藏到托盘（`tray.enabled=true`）。
- [ ] 悬浮窗 520×420、范围 380×260–900×720、frameless、alwaysOnTop 可切换、Esc 隐藏、关闭即隐藏、`skipTaskbar:false`、透明度 0.6–1.0、可拖拽。
- [ ] `window-state.json` 仅存几何；损坏可回退；离屏窗口可回正；多显示器/DIP 校验覆盖。
- [ ] 默认快捷键 `CommandOrControl+Shift+Space` / `CommandOrControl+Shift+Enter`（Windows 显示为 Ctrl），注册时机正确，冲突有反馈，更新可回滚，退出 `unregisterAll`。
- [ ] 托盘菜单含显示主窗口、悬浮窗、打开数据目录、退出；单击显示主窗口；退出走完整流程。
- [ ] 窗口标题、图标常显；无改名/换图标/隐藏任务栏逻辑。

### 17.5 构建与交付

- [ ] `electron-builder.yml` 与 §14.1 一致：`appId=com.interviewcopilot.desktop`、`productName=Interview Copilot`、`artifactName=InterviewCopilot-${version}-${arch}-setup.${ext}`、`files: out/**`、`asar:true`、`extraResources` 映射 `server/app.jar` 与 `runtime/**`。
- [ ] NSIS：非一键安装、`perMachine:false`、可改安装目录、桌面+开始菜单快捷方式、`deleteAppDataOnUninstall:false`。
- [ ] 未签名说明写入 DEPLOYMENT.md；版本号三处一致。
- [ ] dev/prod 的数据目录、渲染入口、CSP、DevTools 差异与 §13 一致。

### 17.6 一致性与红线

- [ ] 端口、`/api/v1`、`X-ICP-Token`、`ICP_*` 环境变量与基线 §4/§5 一致（基线 §15.1）。
- [ ] IPC 通道名与 preload API 在 ELECTRON/SECURITY/DEVELOPMENT 一致（基线 §15.5）。
- [ ] 窗口名、路由、快捷键默认值、设置键名一致（基线 §15.6）。
- [ ] 产品红线在本文、PRD、SECURITY、ARCHITECTURE 中表述一致，且无违规功能描述（基线 §15.10）。
- [ ] 文档未声称任何已完成的开发/测试结果；设计补充均以 `> 设计补充：` 标注。
