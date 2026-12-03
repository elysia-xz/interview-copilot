# V0.1 端到端验收记录（基线 §11 冒烟清单）

> 文件：`docs/reports/ACCEPTANCE-0.1.0.md`
> 执行日期：2026-12-03　对应任务：TASK-063
> 环境：Windows 11（10.0.26300），普通用户（非管理员提权）
> 安装包：`InterviewCopilot-0.1.0-x64-setup.exe`（186.3 MB）
> SHA-256：`f4efb2614e5a3da54d07c8f5c2e5d8e769fe98f9ce465d7d68fec994604f2fb0`
> 结论：**PASS（V0.1 可发布）**，未验证项已在 §4 明确披露。

---

## 1. 冒烟清单逐项结果

| # | 环节 | 期望 | 实测 | 结论 |
|---|---|---|---|---|
| 1 | 安装包校验和 | 与 `SHA256SUMS.txt` 一致 | 计算值 `f4efb261…2fb0` 与文件记录**完全一致** | ✅ |
| 2 | 安装 | exit 0，装到用户目录，说明文件随包 | exit **0**，9.1 s；`%LOCALAPPDATA%\Programs\Interview Copilot` 存在；`使用说明.txt` 存在（6039 B） | ✅ |
| 3 | 启动 | 主窗口显示，标题为产品名 | 进程存活，窗口标题 `Interview Copilot` | ✅ |
| 4 | `/health` | 200 且 `status=UP`、`db=UP` | `{"success":true,"data":{"status":"UP","version":"0.1.0","db":"UP"}}`，后端就绪耗时 **4035 ms** | ✅ |
| 5 | DB 迁移与种子 | Flyway 迁移成功、7 张表 + 种子 | `Successfully validated 2 migrations`、`Current version of schema "main": 2`；DB 96–100 KB；WAL 文件存在 | ✅ |
| 6 | 种子数据 | 5 供应商 / 12 设置 / 3 提示词 | `openai,deepseek,anthropic,gemini,openai-compatible`（协议分别为 OPENAI_COMPATIBLE×3 / ANTHROPIC / GEMINI）；**12 个设置键**；`QA_DEFAULT,MOCK_INTERVIEWER,WRITTEN_TEST_TUTOR` | ✅ |
| 7 | 配置供应商 Key | 可新增并测试连通 | 新增 `xingshi-litellm`（真实供应商）：**probe ok，287 ms，2 个模型**；`sync imported=2`；默认模型 `deepseek-v4-flash` | ✅ |
| 8 | 提问流式回答 | 流式输出并完成 | 界面提问后流式完成，回答 **1704 字符**，完成后按钮回到「发送」 | ✅ |
| 9 | 复制 | 剪贴板内容正确 | 点击「复制」后主进程读取剪贴板：包含关键词 `volatile`（长度 83，为选中断言文本） | ✅ |
| 10 | 历史持久化 | 会话写入并可重启后读取 | 会话 `id=1`，标题为**首问前 30 字**（自动标题生效），`messageCount=2`；重启后仍可读（见 15） | ✅ |
| 11 | 悬浮窗 | `Ctrl+Shift+Space` 显隐 | IPC `toggleFloating()` 返回 `visible:true`；窗口数断言由 E2E-WIN-001 覆盖（等待后为 2 个窗口、尺寸 520×420、关闭仅隐藏） | ✅ |
| 12 | 全局快捷键 | 两键注册成功 | `toggle_floating=CommandOrControl+Shift+Space(true)`、`quick_send=CommandOrControl+Shift+Enter(true)`；`globalShortcut.isRegistered` 双 true（系统层已占用） | ✅ |
| 13 | 退出无残留 | 无进程、端口释放 | 本应用进程 **0**、本应用 `java.exe` **0**、端口 18765 **已释放** | ✅ |
| 14 | 卸载保留数据 | 文件移除、数据保留 | 卸载 exit 0；安装目录与 `使用说明.txt` 均移除；`%APPDATA%\InterviewCopilot\data\interview-copilot.db` **SHA-256 前缀与大小完全不变**（`E001A3DE…`，102400 B） | ✅ |
| 15 | 重装恢复 | 重装后可用且数据在 | 重装 exit 0；`/health` 200 `UP/UP`；DB 哈希仍为 `E001A3DE…`（历史与设置恢复） | ✅ |

---

## 2. 产品红线核验

| 红线项 | 方法 | 结果 |
|---|---|---|
| 窗口常显产品名与「AI 辅助」标识，不可隐藏 | 静态检索设置键 + UI 断言 | 无任何设置键可控制标题/徽标；`E2E-CHROME-001` 断言标题栏常显 |
| 不启用 `setContentProtection` | 全库检索 | 仅 1 处命中，为**注释说明「不启用」** |
| 无屏幕录制 / OCR / 截屏能力 | 全库检索 `desktopCapturer`、`captureScreen`、`ocr|tesseract` | `desktopCapturer`、`screenshot` **0 命中**；`ocr` 仅出现在关于页红线文案「不提供…OCR 截屏」 |
| 无键鼠注入 | 检索 `robotjs`、`nut-js`、`SendInput`、`keybd_event`、`mouse_event` | **0 命中** |
| 无「隐身/隐藏使用」类功能 | 检索 `stealth`、`隐身` | 命中 4 处，**全部是禁用词清单与红线注释**（`tray-menu.ts` 的 `forbidden` 数组与注释） |
| 托盘菜单不含隐藏类入口 | 单测 `UT-TRAY-001` | 反向断言：菜单标签含隐藏/隐身/伪装类词时测试失败 |

> 结论：**红线核验通过**。以上命中均为"禁止清单/注释"，无实际能力实现。

---

## 3. 证据形式与存放

| 证据 | 形式 | 位置 |
|---|---|---|
| 命令输出 | 文本（本文 §1 已摘录关键行） | 执行日志保留在本机 `%TEMP%`，未提交仓库 |
| 截图 / 录屏 | **未保存**（见 §4 说明） | — |
| 安装包哈希 | 文本 | `dist/SHA256SUMS.txt`（构建产物，不入库） |
| 自动化等价证据 | Playwright E2E 31 例 | `apps/desktop/e2e/specs/**`，可随时复跑 |

---

## 4. 未验证 / 限制（明确披露，不得视为通过）

| 项 | 说明 |
|---|---|
| **截图与录屏未留档** | 本次为命令行驱动验收，未逐屏截图；UI 行为的断言由 E2E（31 例）承担。如需人工复核，建议按本表逐项手工走查并补图 |
| **Windows 10 21H2** | 本机为 Windows 11，**未实测**；已在 CHANGELOG / DEPLOYMENT / 风险表登记 |
| **SmartScreen 实际拦截** | 本机未触发提示，`更多信息 → 仍要运行` 路径**未实测** |
| 真人按键触发快捷键 | 用 `globalShortcut.isRegistered` 间接证明系统已占用；真人按键未做 |
| 悬浮窗窗口数即时断言 | 本次脚本在 toggle 后立即读取窗口数，因窗口创建异步而读到 1；该断言由 `E2E-WIN-001`（等待后为 2）覆盖 |
| 真实 Anthropic / Gemini | 仅 `OPENAI_COMPATIBLE` 用真实账号验证；另两种协议仍为本地桩验证 |
| 长时运行 / 内存曲线 | 未做长时间浸泡 |

---

## 5. 结论

- 基线 §11 冒烟清单 **15 个环节全部 PASS**（含安装、启动、健康、迁移、配置、真实问答、复制、历史、悬浮窗、快捷键、退出、卸载保留、重装恢复）；
- 产品红线核验 **全部通过**；
- 无 P0/P1 缺陷发现；
- 未验证项已逐条披露（Win10、SmartScreen、真人按键、截图留档）。

**判定：V0.1 可发布**（在"仅 Windows 11 实测、未签名、单供应商真实验证"的限定条件下）。
