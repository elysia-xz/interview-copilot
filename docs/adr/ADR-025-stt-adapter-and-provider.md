# ADR-025：STT 语音输入适配器与供应商（V0.2 不含 TTS）

- 状态：**已批准**（2026-12-04，第二轮决策；**TTS 已明确排除**）
- 追加位置：ADR-024 之后（追加式，不改冻结基线）
- 关联：ADR-008（HttpClient）、ADR-009（单连接池）、ADR-019（凭据）、ADR-023（上传安全）、ADR-026（语音隐私）
- 影响文档：ARCHITECTURE.md、API.md、DATABASE.md、AI-INTEGRATION.md、DEPLOYMENT.md

---

## 1. 背景与范围

V0.2 只做**语音转文字（STT）**：用户录一轮语音 → STT 转写 → 用户编辑确认 → 提交现有 AI Gateway → SSE 文字回答。

**明确排除（不再评估、不排任务）**：

| 排除项 | 原因 |
|---|---|
| TTS 供应商接入 | 用户确认 V0.2 不需要 |
| AI 语音播放 | 同上 |
| WebSocket / 全双工 | 轮次式已满足；WS 属架构级变更 |
| 本地 Whisper 等原生模型 | 违反"避免需本地编译的 Node 原生模块"约束，且体积大 |
| 改造现有 LLM 适配器以支持音频 | STT 与 LLM 契约不同，强行合并会让两套契约变形 |

## 2. 决策

### 2.1 独立 STT SPI（不复用 `AiProtocolAdapter`）

```java
public interface SttProtocolAdapter {
    SttProtocol protocol();                                   // 供应商协议
    SttResult transcribe(SttRuntimeConfig cfg, SttAudio audio); // 音频 → 文本
}
```
`SttResult` = `{ text, language, durationMs, providerRequestId? }`。
理由：LLM 适配器契约是"消息 → 流式事件"；STT 是"二进制 → 文本"。二者生命周期、错误码、计费维度都不同。

### 2.2 供应商配置：新增 `stt_provider` 表

| 方案 | 评价 |
|---|---|
| 复用 `ai_provider`（加 `protocol=OPENAI_STT`） | ❌ 该表语义是 LLM 供应商，会污染"模型同步/默认模型/探测"逻辑 |
| **新增 `stt_provider`（采纳）** | ✅ 独立语义与开关；与 ADR-021"只增表"一致 |
| 环境变量/配置文件 | ❌ 与现有"界面配置 + CredMan"体验割裂 |

`stt_provider` 列（V8 迁移；TASK-077 已使用 V6，版本号顺延）：`id, code, name, protocol, base_url, language, enabled, is_builtin, sort_order, credential_ref, key_hint, created_at, updated_at`。

### 2.3 凭据命名（扩展，需注意旧清理逻辑）

- 新前缀：**`InterviewCopilot:stt-provider:<code>`**；
- 现有 `MaskUtil.TARGET_PREFIX = "InterviewCopilot:ai-provider:"` 保持不变；
- 孤儿清理只处理 `ai-provider` 前缀，**天然不会误删**新前缀；但必须补测试锁死这一点（ADR-026 §4）。

### 2.4 传输：轮次式 HTTP（不引入 WebSocket）

```
渲染层 getUserMedia → MediaRecorder(webm/opus) → 停止 → Blob
  → POST /voice/stt  (multipart, X-ICP-Token, ≤5 MB)
  → 200 JSON { text, durationMs }
  → 用户编辑确认 → POST /chat/completions（现有 SSE 链路）
```
- **不新增 IPC 通道**（渲染层直接 `getUserMedia`）；
- 单次请求超时预算 ≤ 30 s；失败 → 前端降级文字输入（不阻塞会话）。

### 2.5 麦克风权限（安全面变更，最小化）

主进程必须新增：

```ts
session.setPermissionRequestHandler((wc, permission, cb) => {
  cb(permission === 'media' && isOwnAppOrigin(wc.getURL()))
})
session.setPermissionCheckHandler((_wc, permission, origin) =>
  permission === 'media' && isOwnAppOrigin(origin))
```
- 只允许 `media`，且只允许**自身应用源**（`file://` 或 dev 的 `http://localhost:5173`）；
- 其余权限（摄像头、地理位置、通知、剪贴板读…）一律拒绝；
- 录制期间必须有**可见指示**（标题栏/悬浮窗标记），不得隐蔽录音。

### 2.6 与数据库连接池的关系（ADR-009）

STT 网络调用**不得**在持有数据库连接的同一事务内执行（`Hikari max=1`，会自锁）。实现时事务边界收紧到"写转写记录"这一步（与 D-132 同类教训）。

## 3. 后果

**正面**：不新增 IPC/WS 依赖；STT 可独立替换供应商；失败可降级为文字，不影响主链路。
**代价**：新增 1 张表 + 1 个 SPI + 1 个权限处理器；需要核实第三方数据政策（见 ADR-026）；真实麦克风只能手工验收。

## 4. 被否决的方案

| 方案 | 否决原因 |
|---|---|
| 用 LLM 适配器直接传音频 | 当前 LLM（deepseek）不支持音频；且会把两套契约耦合 |
| WebSocket 流式转写 | 用户明确不要求全双工；新增 WS 属架构级变更 |
| 渲染层直连供应商（带 Key） | Key 会进入渲染进程，违反 ADR-019 的凭据边界 |
| 本地模型 | 违反"无原生模块"约束 |
