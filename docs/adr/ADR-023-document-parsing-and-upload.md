# ADR-023：V0.2 文档解析、上传通道与隐私边界

- 状态：**已批准**（2026-12-04，决策 D1/D2/D3/D6）
- 追加位置：ADR-022 之后（追加式，不改冻结基线）
- 关联：ADR-019（凭据）、ADR-021（数据模型）、ADR-022（防编造）
- 影响文档：ELECTRON.md（**不改通道表**）、SECURITY.md、API.md、DEPLOYMENT.md

---

## 1. 背景与决策依据

| 决策 | 结论 |
|---|---|
| D1 | 文件解析放在 **Java 后端**（PDFBox + Apache POI） |
| D2 | 批准新增两个依赖，**已按实测核对**版本/许可证/依赖树/体积（见 §2） |
| D3 | **不新增任何 IPC 通道**；前端用渲染层 `<input type="file">` + `FormData` 上传 |
| D6 | 必须能查看"本次发送给 AI 的内容" |

## 2. 依赖实测结论（2026-12-04，真实测量非估算）

| 项 | 结果 |
|---|---|
| PDFBox | `org.apache.pdfbox:pdfbox:3.0.5`（传递 `pdfbox-io`、`fontbox`），许可证 **Apache-2.0**（父 POM 声明） |
| POI | `org.apache.poi:poi-ooxml:5.4.1`（传递 `poi`、`poi-ooxml-lite`、`xmlbeans 5.3.0`、`commons-compress 1.27.1`、`commons-io 2.18.0`、`curvesapi`、`commons-collections4`、`log4j-api`、`commons-math3`、`SparseBitSet`），许可证 **Apache-2.0** |
| 与 Spring BOM 一致性 | `commons-lang3 3.17.0`、`log4j2 2.24.3`、`commons-codec 1.18.0` **与 Boot 3.5.16 托管版本一致**，无冲突 |
| 新增 jar 体积（已确认部分） | 17.76 MB（`poi-ooxml-lite 5.72` + `poi 2.86` + `xmlbeans 2.11` + `pdfbox 1.96` + `poi-ooxml 1.94` + `fontbox 1.57` + `commons-compress 1.04` + `commons-io 0.51` + `pdfbox-io 0.05`） |
| **app.jar 实测** | 42.23 MB → **64.01 MB（+21.79 MB）** |
| **安装包实测** | 186.3 MB → **205.6 MB（+19.3 MB）** |

> **更正记录**：评估阶段估算为"约 +12 MB"，**实测 +19.3 MB，估算不成立**。以实测为准。
> 若后续需要压缩，可选方案（需另行批准）：DOCX 改用 JDK 自带 `java.util.zip` + `javax.xml` 解析（可省 POI 子树约 12 MB），
> 但会牺牲复杂 DOCX 的兼容性。**V0.2 按已批准的 POI 方案执行。**

## 3. 解析实现约束

| 项 | 约束 |
|---|---|
| PDF | PDFBox `Loader.loadPDF` + `PDFTextStripper`；加密 PDF → `PROFILE_PARSE_FAILED`（不尝试破解） |
| DOCX | POI `XWPFDocument` 段落 + 表格文本；`.doc`（旧版二进制）**不支持**，明确报错 |
| TXT | UTF-8 优先，失败回退 GBK 探测；BOM 处理 |
| 扫描件 | 提取文本为空 → 明确提示"该 PDF 可能是扫描件，请粘贴文本" |
| 位置 | `document/` 包；解析结果只回 `content_text` + 统计（页数/字符数），不落盘中间文件 |

**明确不承诺**：OCR、复杂版式还原、表格结构还原、`.doc`、加密文档。

## 4. 上传通道（D3：不新增 IPC）

**不新增** `icp:dialog:open-file` / `icp:fs:read-file`，基线 §5 与 ELECTRON.md §7.1 的通道表**保持不变**。

采用：渲染层 `<input type="file">` 选择 → `FormData` → `POST /profile/resumes/import`（`multipart/form-data`）。

### 4.1 必须验证的安全项

| # | 检查 | 要求 |
|---|---|---|
| S1 | 启动令牌 | `X-ICP-Token` 必带且有效（`LocalTokenFilter` 已覆盖非 `/health` 请求）；**multipart 请求不得豁免** |
| S2 | 请求来源 | 仅接受 `127.0.0.1` 同源；`Origin`/`Referer` 若存在必须匹配应用 origin；CORS 白名单不放宽 |
| S3 | 文件类型 | 扩展名 + `Content-Type` + **魔数**三重校验：PDF `25 50 44 46`、DOCX `50 4B 03 04` 且包内含 `word/document.xml`、TXT 按 UTF-8 可解码性判定 |
| S4 | 文件大小 | 单文件 ≤ 5 MB；超过 `DOC_TOO_LARGE`；同时限制 `spring.servlet.multipart.max-file-size` 与业务校验两层 |
| S5 | 文件名 | 不落盘、不回显原始路径；只把 `file_name` 作为展示字段（长度截断、去除路径分隔符与控制字符） |
| S6 | 内容 | 解析后正文 ≤ 200 KB，超出截断并提示 |
| S7 | 失败处理 | 任何异常 → 统一错误码 + 可读原因；不返回堆栈、不回显文件内容 |

## 5. 隐私边界（D6 落地）

- 简历原文、JD 原文、事实均**只存本地**；不引入云端账号/同步。
- **只有用户显式触发** AI 动作（解析/问答/面试/评价）才发送；发送内容 = 证据集 + 岗位要求（**非整份简历**）。
- 界面必须能查看**本次实际发送**的：个人事实（含 fact_id 与来源）、岗位要求（MUST/NICE）、通用知识指令段；并提供复制/关闭。
- 日志：只记长度/条数/耗时/错误码；`privacy.logPromptContent` 默认关闭（沿用 V0.1）。
- 删除简历/岗位后：级联删事实与索引，引用它的会话再请求返回明确错误。

## 6. 后果

**正面**：不改基线 IPC 表；解析能力在 Java 侧可单测；上传面小（一个 multipart 端点）。
**代价**：安装包 +19.3 MB；`input type=file` 无法设置默认目录（体验略逊于原生对话框）；`.doc` 不支持。

## 7. 被否决的方案

| 方案 | 否决原因 |
|---|---|
| Electron 侧解析（pdfjs/mammoth） | 需新增 IPC/Node 依赖，且要防原生模块；与"主进程不读文件内容"的既有边界冲突 |
| 新增文件选择 IPC | 违反基线 §5「除通道表外不得新增」；渲染层 `input` 已够用 |
| 只支持粘贴文本 | 不满足 FR（PDF/DOCX 上传） |
| 解析前把文件写到临时目录 | 增加残留与隐私风险；内存流解析即可 |
