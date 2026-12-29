# TASK-096-A 本地实时 STT 技术验证报告（第一阶段：检查与验证方案）

> 日期：2026-12-29。
> **阶段状态：第一阶段（检查报告 + 建议验证方案）已完成，STAGE-1 REVIEW PENDING（等待审核）**。
> 本轮**没有下载模型/轮子、没有安装依赖、没有启动识别服务、没有使用真实麦克风、没有运行推理**；下文所有运行/性能/识别/离线结果均按 **NOT TESTED** 列出。未修改生产代码、依赖清单（`package.json` / `pom.xml`）、数据库、正式 STT Adapter、正式启动流程、冻结基线与既有 ADR。
> 证据性事实：截至本报告写入前，仓库分支 `main`，HEAD `ae4c6a3db56e399dcb39075c6913a8cc7b4f61f7`（`docs(v0.3): close TASK-092 and record V0.3 engineering review`），`origin/main` 同 SHA，工作区 0 行；本轮只改 `docs/` 下两个文档 + 新增本报告（见 §16）。

## 1. 测试环境（本机只读检查，2026-12-29 19:16–19:20 +08:00）

| 项 | 实测 |
|---|---|
| OS | Microsoft Windows 11 家庭版 中文版，Version 10.0.26300，Build 26300，64-bit |
| CPU | 12th Gen Intel Core i7-12700H，14 核 / 20 逻辑处理器，MaxClockSpeed 2300 MHz |
| 内存 | 总 16,176 MB；检查时空闲约 1,865 MB（晚些时候机器有其他进程，测试时需关闭占用） |
| GPU | NVIDIA GeForce RTX 3060 Laptop GPU（ADAPTERRAM 约 4 GB 报告值），NVIDIA 驱动 591.86；`nvidia-smi` 显示驱动支持的 CUDA Version 13.1，显存 6144 MiB（当时已用 1238 MiB）。**CUDA Toolkit 未安装**：`C:\Program Files\NVIDIA GPU Computing Toolkit\CUDA` 不存在，`nvcc` 不在 PATH，`CUDA_PATH`/`CUDA_HOME`/`CUDNN_PATH` 为空。虚拟显示适配器也有（ToDesk Virtual Display Adapter）。 |
| 磁盘 | C: 200 GB 中剩 16.5 GB；D: 274.6 GB 中剩 139.1 GB；E: 931.5 GB 中剩 306.6 GB（空间足够做隔离安装；建议模型/venv 放独立临时目录） |
| Python | `py -3.11` → Python **3.11.9**（Python 3.11 64-bit；`python --version` 同），`pip 24.0`，`venv` 模块存在（`importlib.util.find_spec('venv') is not None`） |
| 已装相关包 | `pip list` 中没有 sherpa-onnx / onnxruntime / websockets / sounddevice / soundfile；只有 `numpy 1.26.0` 等无关包。没有改动任何包。 |
| 音频设备 | Windows 可见 OK 的设备：`麦克风 (NVIDIA Broadcast)`、`麦克风 (Steam Streaming Microphone)`、`麦克风阵列 (Realtek(R) Audio)`；另见 Steam 播放设备、Realtek 扬声器、NVIDIA 虚拟音频。**这些只是设备端点存在，未测试默认输入设备、采样率或真实录音。** |
| 网络 | 研究期间到 github.com / pypi.org / k2-fsa.github.io 的 HTTPS HEAD 均返回 200（仅用于查元数据；未下载模型/依赖） |

> 注：Windows 显示 “Version 10.0.26300” 是 Windows 11 的 NT 版本格式，不是 Windows 10。Python 是 WindowsApps 下的系统 Python 3.11.9，本阶段只用它检查；阶段 2 将用独立 venv，不安装任何全局包。

## 2. 任务编号与仓库状态

| 检查 | 结果 |
|---|---|
| Git | 分支 `main`，HEAD `ae4c6a3…`，`origin/main` 同 SHA；`git status --porcelain -uall` 0 行（本轮开始前）；最近提交含 `627057a` TASK-092 代码、`309225e` 人工验收记录、`ae4c6a3` V0.3 工程审查 |
| 冻结基线 | `docs/_design-baseline.md` 未改（本轮不修改）；ADR-021～027 未改。 |
| 原有 **TASK-096** | 在受版本控制的全部文件中检索 `TASK-096`/`096-A`/`LOCAL-STT`（`git grep -n -i 'task-096\|096-a\|local-stt' HEAD`）为 **0 命中**；`docs/TASK-PLAN.md` 现有 V0.3 仅 TASK-092（DONE）与 TASK-093（草案），没有 TASK-094～099 任务行/卡片。**当前 checkout 中不存在原有 TASK-096，也不存在 TASK-096-A。** |
| 编号冲突判断 | **无法确认“原有 TASK-096”**（用户提到其可能存在，但当前仓库没有记录）→ 不覆盖/不改任何已有编号；按用户本次给定的 **TASK-096-A** 名称记录为「待确认编号」，在 `TASK-PLAN.md` 作为新条目登记、不改动 TASK-092/093 或任何旧任务。若 Lead 另有 TASK-096 计划，建议把本任务作为它的子任务（096-A）编号挂接，不要改原有 096 的编号或内容；是否把 096 正式写入计划由 Lead 决定。 |

**结论**：仓库内无编号冲突可直接核对；但"原有 TASK-096"在本仓库缺失，编号归属需 Lead 确认（报告此不确定性，不擅自决定）。

## 3. 官方代码来源、研究与版本

| 项 | 值（查询日 2026-12-29） |
|---|---|
| 项目 | `k2-fsa/sherpa-onnx`（GitHub），默认分支 `master`，当前 master SHA `46cd86d3a925ef7b6e7acad0a12832d5f933615b`；查询时星标约 16,975、fork 约 2,097；仓库 `license.spdx_id=Apache-2.0`，`LICENSE` 文件为 Apache License 2.0 |
| 最新软件版本 | `v2.0.4`，published_at `2026-12-09T09:38:11Z`。注意：GitHub 的 "latest release" API 当时返回的是 `asr-models-rknn`（2026-12-28，模型资产 release，140 assets），不是软件版本；软件 release 之后还有 `nightly`（2026-12-21）等滚动构建。 |
| 官方 Python 包 | PyPI `sherpa-onnx` **2.0.4**（`license`: "Apache licensed, as found in the LICENSE file"，`requires_python`: ≥3.7，无额外 `requires_dist` 除 core）；`sherpa-onnx-core` **2.0.4**（`license=Apache-2.0`）；`sherpa-onnx-bin` **2.0.4**（`license=Apache 2.0`）；`sherpa-onnx`/`sherpa-onnx-bin` 都要求 `sherpa-onnx-core==2.0.4` |
| 官方 CPU 安装方式（文档） | `pip install sherpa-onnx sherpa-onnx-bin`：Method 1 “pre-compiled wheels, CPU only”，支持 Windows x64/x86；安装后会安装 `sherpa_onnx_core`、`sherpa_onnx_bin`、`sherpa_onnx` 三个包。CPU 是默认 `provider=cpu`；CUDA 需另装 CUDA 版本 wheel 并传 `provider=cuda` |
| Windows CPU 预编译发行物 | GitHub `v2.0.4` 资产中有 `sherpa-onnx-v2.0.4-win-x64-shared-MD-Release-no-tts.tar.bz2`（GitHub API 报 **26.3 MiB**）——官方预编译的 Windows x64 运行时（C++ 共享库/可执行文件），另有 win-x86-win-arm64、jni、debug/static 等；**并非只有源码构建路径**（未下载/未运行验证） |
| Windows CPU PyPI wheel（3.11 x64） | `sherpa_onnx-2.0.4-cp311-cp311-win_amd64.whl`（2.70 MiB）；`sherpa_onnx_bin-2.0.4-py3-none-win_amd64.whl`（27.41 MiB）；`sherpa_onnx_core-2.0.4-py3-none-win_amd64.whl`（17.50 MiB）；**压缩 wheel 合计约 47.6 MiB**（元数据大小，不是安装后磁盘大小；未下载）。cp311 win_amd64 从 cp37～cp315 均有，覆盖本机 Python 3.11 |
| 官方 WebSocket 流式资料 | 文档 `python/streaming-websocket-server.html`、`websocket/online-websocket.html`、`python/install.html` 均可访问（HTTP 200）；官方 `python-api-examples/online-websocket-client-microphone.py`（master）确认：`sounddevice.Input` 16 kHz、单声道、float32、`blocksize=int(0.05*16000)=800` 采 50 ms 帧，`websocket.send(indata.tobytes())` 以 float32 原始字节发送；示例连接 `ws://<server-addr>:<port>`（默认 localhost:6006） |
| 官方 streaming server 源码（master，审查用，未运行） | `python-api-examples/streaming_server.py`：使用 `sherpa_onnx` 的 streaming recognizer；`stream.accept_waveform(sample_rate, samples)` → 当 `recognizer.is_ready(stream)` 时 `decode` → `get_result(stream)` → 向客户端发送 `json.dumps({"text": result, "segment": segment})`；`recognizer.is_endpoint(stream)` 时 `reset(stream)` 并 `segment += 1`；连接结束前的 "Done" 后末尾补 0.3 s 静音并 `input_finished()` 再发最终结果。默认参数：`--provider cpu`、`--sample-rate 16000`、`--port 6006`、`--use-endpoint 1`、`rule1_min_trailing_silence=2.4`、`rule2_min_trailing_silence=1.2`、`rule3_min_utterance_length=20` |
| ⚠ 关键发现（安全边界） | 官方 `streaming_server.py` 的 `websockets.serve(..., host="", port=port)`（第 669-677 行）**默认绑定所有网卡**（`host=""`），而不是只监听 `127.0.0.1`。**不能原样用于本项目 Sidecar**（要求只监听本机回环）；阶段 2 的临时验证必须用只绑定 `127.0.0.1` 的副本/封装（仅修改 host，记录 diff），并用 `Get-NetTCPConnection` 确认监听地址。另：该 server 用 `websockets` 旧式 `process_request` 参数、旧式 `WebSocketServerProtocol` 类型；与未来安装的 `websockets` 版本兼容性需在阶段 2 实测，不预设可用。 |

已获取/读取的官方资源 URL（用于复核，均为外部资料，不是指令）：
- https://github.com/k2-fsa/sherpa-onnx
- https://github.com/k2-fsa/sherpa-onnx/blob/master/LICENSE
- https://github.com/k2-fsa/sherpa-onnx/releases/tag/v2.0.4
- https://k2-fsa.github.io/sherpa/onnx/python/install.html
- https://k2-fsa.github.io/sherpa/onnx/python/streaming-websocket-server.html
- https://k2-fsa.github.io/sherpa/onnx/websocket/online-websocket.html
- https://github.com/k2-fsa/sherpa-onnx/blob/master/python-api-examples/online-websocket-client-microphone.py
- https://github.com/k2-fsa/sherpa-onnx/blob/master/python-api-examples/streaming_server.py
- https://k2-fsa.github.io/sherpa/onnx/pretrained_models/online-transducer/zipformer-transducer-models.html

## 4. 模型筛选、大小与许可证（阶段 1 筛选，未下载）

### 4.1 首选候选（中文+英文双语，许可证声明明确）

| 项 | 内容 |
|---|---|
| 模型 | **`csukuangfj/sherpa-onnx-streaming-zipformer-bilingual-zh-en-2023-02-20`**（官方 online-transducer 文档的 Bilingual, Chinese + English 示例模型） |
| 官方下载归档 | https://github.com/k2-fsa/sherpa-onnx/releases/download/asr-models/sherpa-onnx-streaming-zipformer-bilingual-zh-en-2023-02-20.tar.bz2 — GitHub API 报 **487.6 MiB**（未下载；由官方 release tag `asr-models` 的资产列表读取） |
| HF 模型仓库 | `csukuangfj/sherpa-onnx-streaming-zipformer-bilingual-zh-en-2023-02-20`，HF API `sha=98590b7ed6443e77b714204da2757d75e1a642f4`、`lastModified=2024-05-28`、`gated=false` |
| 文件大小（HF tree，MiB） | encoder int8 173.5 / encoder fp32 314.8；decoder int8 12.5 / fp32 13.2；joiner int8 3.1 / fp32 12.2；`tokens.txt`、测试 wav 等小文件。官方 int8 示例使用 encoder **int8** + decoder **fp32 13.2** + joiner **int8**（约 189.8 MiB 模型权重，另加 tokens 等小文件；这是从 HF 文件大小得到的估算合计，**未实测解压/加载**）。 |
| 许可证（候选审查） | 转换/发布仓库 HF API `cardData.license=apache-2.0`，`README.md` front matter `license: apache-2.0`，tags `license:apache-2.0`；其上游 torchscript 来源 `pfluo/k2fsa-zipformer-chinese-english-mixed` 的 HF 元数据与 README front matter 也声明 `apache-2.0`（`language: zh,en`，`gated=false`）；另一个转换仓库 `csukuangfj/k2fsa-zipformer-chinese-english-mixed` 也声明 apache-2.0。README 说明训练代码来自 k2-fsa/icefall；上游模型卡提到训练 `training_subset: 12k_hour`、AIShell-1/Wenetspeech 测试结果。 |
| 许可审查结论（阶段 1） | **候选通过初步筛选：代码、PyPI 运行时、模型发布页均声明 Apache-2.0**。但注意：这是模型上传者的许可证声明，Apache-2.0 允许商业使用与再分发（须保留版权/许可/NOTICE、标注修改等），**不构成对训练数据来源/商标/其他第三方权利的独立法律保证**；商业发布/再分发前需保留许可证与 NOTICE，并对训练数据来源和第三方组件做法律/合规复核（详见 §12）。 |

### 4.2 备选候选（未选中为第一轮首选，原因如下）

| 模型 | 大小/许可证事实 | 评估 |
|---|---|---|
| `csukuangfj/sherpa-onnx-streaming-zipformer-zh-int8-2025-06-30`（中文） | GitHub 资产 `asr-models` 报 126.5 MiB，`digest: sha256:5a2832047ea1f97dd0dc595b816c230c4bafad65cfc0341fa57517cadc50afd0`；HF API/README 声明 `license: apache-2.0`、`sha=a65c41b6…`；文件 encoder.int8 153.7 MiB、decoder 4.9 MiB、joiner.int8 1.0 MiB；官方文档标注 "Chinese"（更新、更小）。其 README 说明转换自 `yuekai/icefall-asr-multi-zh-hans-zipformer-large`；**该上游 HF 仓库 `gated=auto`，HF API 元数据中未查到 license 字段**（只看到 tensorboard tag） | 新中文模型，适合作为后续**备选/对照**（特别是纯中文精度）候选；但**当前不作为首选**：① 官方文档标 Chinese，不是双语（英文技术术语表现未知）；② 上游来源的许可证元数据缺失/受限，需先核实其许可与数据来源。**未下载/未测试。** |
| `csukuangfj/sherpa-onnx-streaming-zipformer-small-bilingual-zh-en-2023-02-16` | release 资产 437 MiB；HF API 查询该转换仓库返回 401（未获得 license 元数据） | 未进入候选；**许可证未核实**，不用于本阶段首选。 |
| `sherpa-onnx-streaming-zipformer-multi-zh-hans-2023-12-12` | release 资产 296 MiB，sha256 `865308b3…`；API/文档未查到明确 license 声明 | 未进入候选；许可证未核实。 |
| 其他（如 online paraformer、SenseVoice、Whisper 等离线模型） | 官方文档有列出 | **不在本阶段选择范围**：本任务要验证 streaming（不是 VAD 分段后离线识别/固定窗口反复识别）；离线模型不能冒充 streaming。 |

### 4.3 运行时依赖许可证（已核实到本轮能核实的范围）

- `sherpa-onnx` 源码/发布包：**Apache-2.0**（GitHub LICENSE、PyPI license 字段、`sherpa-onnx-core`/`sherpa-onnx-bin` 的 PyPI license 字段均与 Apache 2.0 一致）。
- 推理库 `onnxruntime` PyPI 元数据 `license=MIT License`（v1.32.0）；`onnxruntime-directml` 亦 MIT。sherpa-onnx 核心构建基于 onnxruntime；**完整传递依赖清单/许可证文本未审计**（阶段 2 在独立 venv 安装后读取各 wheel 的 `*.dist-info/licenses`、`LICENSE*`、`NOTICE*` 并 `pip freeze` 固化；本阶段未下载 wheel，无法确认所有打包的第三方库）。
- `websockets`、`sounddevice` 的许可证本阶段未读取（PyPI `license` 字段为空，说明字段不代表无许可；阶段 2 读取安装后的许可证文件再记录）。
- 结论：代码许可证 = Apache-2.0；推理运行时主要组件 = Apache-2.0 + MIT（按公开元数据）；**完整运行时依赖许可证清单 = 阶段 2 待完成**（不属于本阶段"已全部审查"）。

## 5. 推荐部署方式（供阶段 2 在临时目录实施；本阶段未做）

1. **隔离目录与环境**：使用独立临时目录（例如 `C:\icp-env\tmp\task096a\`，不写入仓库；模型放 `models/`，venv 放 `venv/`，harness 放 `harness/`），`py -3.11 -m venv <tmp>\venv`；用该 venv 的 `python -m pip install --no-cache-dir sherpa-onnx==2.0.4 sherpa-onnx-bin==2.0.4 sherpa-onnx-core==2.0.4 websockets sounddevice`（若 warm-up 需要可选 `psutil` 用于内存/CPU 采样；不装入全局环境/项目依赖）。安装后 `pip freeze > ...\freeze.txt` 记录精确版本。
2. **模型**：仅下载上述首选候选的官方 GitHub release `.tar.bz2` 到临时目录（预计 487.6 MiB），校验下载后的 SHA256 并记录；安全解压到临时 `models/`（不放到 `apps/`/`resources/`，不放仓库）；核对 `.onnx`、`tokens.txt` 文件与 README；记录压缩包/解压后大小。**本阶段未下载**。
3. **Sidecar 进程**：使用官方 `streaming_server.py` 的临时副本（不放入生产模块），**仅做必要最小修改**：`host="127.0.0.1"`、端口用临时值（如 6006 未被占用时）并在启动后立即用 `Get-NetTCPConnection -LocalPort 6006 -State Listen` 核实只监听 127.0.0.1；不提高并发；不写音频到磁盘；CPU 默认 `--provider cpu`（显式）。**禁止原样运行官方默认脚本（它会 `host=""` 绑定所有网卡）**。保留原始官方文件与 diff 记录，验证结束后清理或留在 temp。
4. **测试客户端/harness**（临时、独立于仓库）：一个 Python 脚本（待阶段 2 编写/经审核）：用 `sounddevice` 采集默认输入设备 16 kHz、mono、float32、50 ms 块（与官方示例一致），经 `websockets` 连接 `ws://127.0.0.1:6006`；每块发送 `indata.tobytes()`；接收 JSON 并记录 `{recv_time, segment, text}`；记录首个非空文本、segment 变化、设置“我已完成/停止”信号后发送 `Done` 或按官方协议收尾；不保存音频到文件（见 §7 关于“记录音频”的冲突说明）。若官方 server 的消息不含显式 partial/final 标志，临时 wrapper 可在接收端按 segment 变化/连接关闭前最后一条定义并打标签（记录定义；**不冒充模型原生 final 标志**）；不修改模型推理语义。
5. **性能采样**：时间用 Python `time.perf_counter()`（阶段 2）；CPU/内存用 Windows `Get-Counter`/`typeperf` 或可选 `psutil`；加载时间从创建 recognizer 到可接受音频（按主进程启动日志/代码计时）度量；全部标注测量边界与条件（详见 §8）。不在本阶段给数值估计。
6. **验证只读边界**：不修改正式 `apps/server`、`apps/desktop`、`package.json`、`pom.xml`、数据库、正式启动流程、现有 STT 适配器（`VoiceSttService`/`OpenAiSttAdapter` 等不变）；不接入 AI Gateway；不出现在正式 UI；**模型与依赖不进仓库**（临时目录 gitignore 之外）。

## 6. 实时识别验证过程（计划；本阶段全部未执行 → NOT TESTED）

计划在阶段 2 采用**真正的流式在线识别**路径：`sherpa_onnx.OnlineRecognizer`（Zipformer streaming transducer）在独立 sidecar 进程中持续接收音频块，流式更新 encoder 状态并不断输出 partial；端点检测触发后 `reset` 开启新 segment；会话结束/发送 `Done` 后尾部补齐并输出最终结果。

| 步骤 | 计划内容 | 状态 |
|---|---|---|
| S1 | 创建 venv、安装 CPU wheel、记录 `pip freeze`/wheel 许可证；`import sherpa_onnx` 确认加载 | **NOT TESTED**（等待审核批准下载/安装） |
| S2 | 下载/解压首选模型，记录 SHA256 与文件大小 | **NOT TESTED** |
| S3 | 启动 loopback-only sidecar（CPU）；记录启动耗时与日志；确认只监听 127.0.0.1 | **NOT TESTED** |
| S4 | 用临时客户端接真实默认麦克风，开始一轮中文说话；记录 partial 与 segment/final；用 `Done` 或停止信号结束；确认停止后服务仍可接受下一轮 | **NOT TESTED**（需用户实际说话） |
| S5 | 连续多轮（≥3 轮）识别；每轮确认 segment 递增/重置正确；验证服务异常恢复（如客户端断开重连；sidecar 崩溃后按计划重启——具体恢复策略待验证） | **NOT TESTED** |
| S6 | 至少验证一轮非流式对照/声明边界：检查官方 server 是 `is_ready` 驱动的流式解码，不是 VAD 后调用离线模型，也不是固定时间窗口反复调用离线识别。报告中**只把 S4-S5 的 OnlineRecognizer streaming 结果称为“在线流式”**。 | **NOT TESTED** |

**区分定义（写入验收，避免混淆）**：
- *真正在线流式*：同一 recognizer 实例维护流状态，音频到达即 `accept_waveform`，模型按 chunk 增量编码；partial 是当前未结束段的中间结果（由 streaming encoder/decoder 输出），不是把固定窗口音频交给离线模型重解。
- *VAD 分段 + 离线识别*：先用 VAD 切出句段，再用 offline recognizer（如 Whisper/SenseVoice）整体转写；不是本阶段目标；若用它测出的"partial"不能算 Streaming Partial。
- *固定时间窗口反复识别*：每 N 秒截取一段音频用 offline/streaming 模型重新解码整个窗口（滑窗重算）；不属于本次"真正在线流式"。

## 7. Partial / Final Result 测试证据（本阶段：无 → NOT TESTED）

| 项 | 期望/验证方法 | 当前结果 |
|---|---|---|
| Partial Result | 同一轮说话尚未结束时，客户端已持续收到非空、随时间变化的部分文本（记录时间序列与文本片段、segment 值） | **NOT TESTED（无数据）** |
| Final Result | 端点检测后（`is_endpoint=true` → reset → `segment` 递增）或发送 `Done`/停止后收到该轮最终文本；文本应包含本轮全部内容（以实际为准，不预设准确率） | **NOT TESTED（无数据）** |
| 语句结束检测 | 验证 `is_endpoint` 规则（默认 `rule1_min_trailing_silence=2.4s`、`rule2_min_trailing_silence=1.2s`、`rule3_min_utterance_length=20s`；`--use-endpoint=1`）触发 segment 递增；验证不误把 partial 当 final | **NOT TESTED** |
| 停止识别 | 说话结束后发送结束/停止，观察最后一条 final 与连接关闭；再开下一轮（新连接或同一 sidecar 新会话） | **NOT TESTED** |
| 连续多轮 | 多轮识别，segment 编号/文本隔离正确，无跨轮残留 | **NOT TESTED** |
| 异常恢复 | 客户端断开/重连、sidecar 异常退出后的清理与恢复（恢复行为需阶段 2 设计） | **NOT TESTED** |

**重要说明**：官方 `streaming_server.py` 目前每条消息为 `{"text": result, "segment": segment}`，**没有单独的 `is_final`/`type` 字段**；`is_endpoint` 判断后 `reset(stream)` 且 `segment += 1`，末尾 `Done` 后再发一条结果。所以阶段 2 必须明确用什么协议字段/客户端判断"partial"与"final"（例如在临时 wrapper 中基于 segment 变化与 `Done` 后最后一条标注，或写出只用于验证的协议扩展），并在报告中保留原始消息序列作为证据；不能凭印象把中间文本称为 final。**本阶段没有运行，无任何 Partial/Final 实测数据。**

## 8. 中文识别测试计划（本阶段全部 NOT TESTED）

阶段 2 需用户本人用真实麦克风完成（本会话无系统级真实麦克风输入能力，且不能用合成/假音频冒充真实麦克风验收）。每轮记录：转写文本（最终，及关键 partial 序列）、说话内容/场景标签、是否存在错误/漏识/误识、语速或时长（能测则用时间戳）、使用的模型/配置/日期。

| 用例 | 内容 | 状态 |
|---|---|---|
| ZH-01 | 普通中文表达（如自我介绍 1–2 句） | **NOT TESTED** |
| ZH-02 | 中文夹杂英文（如“我负责 Spring Boot 的接口开发”） | **NOT TESTED** |
| ZH-03 | 技术术语：Java、Spring Boot、MySQL、Redis、Kafka、Nacos（逐个/组合） | **NOT TESTED** |
| ZH-04 | 正常语速 | **NOT TESTED** |
| ZH-05 | 较快语速 | **NOT TESTED** |
| ZH-06 | 短暂停顿（1–2 秒）后继续，观察不误切/乱切与 segment 行为 | **NOT TESTED** |
| ZH-07 | 长句表达（约 30–60 秒或不换气的多句） | **NOT TESTED** |
| ZH-08 | 连续多轮（≥3 轮，混合上述类型） | **NOT TESTED** |

**关于“记录实际音频”的冲突（待审核）**：任务文本 5.2 提到“记录实际音频、识别结果和问题”，而同一任务的总体要求/既有 ADR-026 明确“不持久化原始音频”。本报告的建议：**默认不把实际音频写入文件**（只在内存中经过，保存转录文本/时间戳/操作记录/问题）；如果审核要求保留音频样本用于回听，须由用户单独明确批准并限定临时目录、测试后删除，且不得进入仓库/应用数据目录。**本阶段没有录音、没有保存任何音频。** 请审核时确认采用哪种方式。

## 9. CPU 性能记录（本阶段：均未测量 → NOT MEASURED）

| 指标 | 阶段 2 测量方法/定义 | 当前 |
|---|---|---|
| 首个 Partial 延迟 | 从客户端发送第一帧（或用户开始说话标记）到收到首个非空 partial 文本的时间（`perf_counter` 毫秒；注明"从提交首帧起"） | **UNMEASURED** |
| Final Result 延迟 | 从最后音频帧/`Done` 发送到收到该段 final 的时间（区分端点触发与手动停止两种情况） | **UNMEASURED** |
| RTF | 需要明确公式（如服务端解码总耗时 / 音频总时长，或端到端总耗时 / 音频时长）；记录时注明是否含采集、排队、网络/打印开销。用秒表或客户端时间戳计算 | **UNMEASURED** |
| CPU 使用率 | 侧车进程 `%`（任务管理器/`Get-Counter`/typeperf，多核口径注明）；运行中采样（空闲/识别中/峰值） | **UNMEASURED** |
| 内存占用 | 侧车进程工作集/私有字节（RSS/PBI，注明工具与口径），加载后与识别中 | **UNMEASURED** |
| 模型加载时间 | 从启动/创建 recognizer 到第一次可接受音频（或 `create_recognizer` 返回）的耗时，区分 Python 导入与模型加载 | **UNMEASURED** |
| 连续运行稳定性 | 如 10 分钟连续多轮识别，记录崩溃/卡顿/内存增长；若未达到时长则如实标记 | **UNMEASURED** |
| 模型文件大小 | 归档 487.6 MiB（GitHub API）；HF 解压权重见 §4.1；实际解压后/选定 int8 文件合计需阶段 2 `Get-ChildItem -Recurse` 实测 | 归档大小**已从官方元数据得到**；实际解压/加载后的值 **UNMEASURED** |
| 运行时依赖大小 | PyPI wheels（cp311 win_amd64）压缩合计约 47.6 MiB（§3 元数据）；实际 `venv` 安装后目录大小需阶段 2 实测（含 onnxruntime 原生库等） | 压缩包大小**元数据已得**；安装后大小 **UNMEASURED** |

**本阶段没有运行识别，因此没有任何延迟/RTF/CPU/内存/加载时间实测数值。** 不把官网示例数字或别人的基准当作本机实测。

## 10. 离线运行验证（计划；本阶段 NOT TESTED）

计划步骤（需用户同意暂时断网/禁用网络后执行，或在不影响当前远程会话的前提下用防火墙阻断该 Python 进程的外网——具体方式由用户决定）：
1. 完成模型下载与校验后，关闭网络（断开 Wi-Fi/以太网或用户认可的等效断网方式）；
2. 在本地 venv 中启动 loopback-only 侧车（CPU），用真实麦克风按 §8 测一轮；
3. 检查 `Get-NetTCPConnection -OwningProcess <sidecar pid>`：监听地址应只有 `127.0.0.1:<port>`，**不得有到外网/远程地址的 Established 连接**；检查日志/代理/HTTP 客户端代码路径，确认除本机 WebSocket 外无网络调用；
4. 验证结果记录为 PASS/FAIL（并说明断网方式）；如果无法安全断网或未执行，须标 **NOT TESTED**，不得以"模型是本地文件"推断通过。

**当前状态：NOT TESTED。** 代码/文档层面拟只用本地模型和 `ws://127.0.0.1` 回环调用；未运行，不能声称已验证零意外外联；本项目要求不上传音频到云端。

## 11. GPU 验证状态

- 本机**有 NVIDIA GPU 硬件**（RTX 3060 Laptop GPU，驱动 591.86，`nvidia-smi` 报 driver CUDA Version 13.1；显存 6144 MiB，监控时已用 1238 MiB）。
- **未发现 CUDA Toolkit 安装**（无 CUDA 安装目录/`nvcc`，CUDA_PATH 等为空）；没有安装 CUDA Toolkit、没有修改系统环境变量、没有装 GPU 版本 wheel、没有运行 GPU 推理。
- 官方文档区分 CPU-only `sherpa-onnx` 与 CUDA 版本（Python 安装 Method 2/3，需 CUDA 11.8 或 CUDA 12.8+CUDNN9 的 wheel 与对应运行时；`provider=cuda` 才用 GPU，默认 `cpu`）。这些条件本阶段**未验证**（驱动 CUDA 版本是驱动支持的 API 上限，不等价于 CUDA Toolkit/cuDNN 就绪）。
- **结论：GPU 未验证（NOT VALIDATED）；本阶段只做 CPU 验证准备；不能用 CPU 结果代替 GPU 结果，也不能声称 CUDA 可用。** 后续 GPU 验证需要单独批准安装 CUDA 版 wheel/所需运行时（不改系统环境变量/不装 CUDA Toolkit，除非先报告必要性并获批准）。

## 12. 当前问题与限制（阶段 1）

1. **架构冲突待决策**：`ADR-025`（V0.2）明确选择“轮次式 HTTP，不引入 WebSocket”，并把“本地 Whisper 等原生模型”列入排除项（理由：原生模块约束/体积大）。本任务方向是 **独立 Python Sidecar + 本机 WebSocket + 本地 sherpa-onnx 流式模型**，属于架构扩展/变化，与 ADR-025 的排除表冲突。**本轮不得修改旧 ADR/冻结基线**；建议在进入阶段 2/生产集成前新增 **ADR-028（本地流式 STT Sidecar：进程边界、回环 WebSocket、生命周期、无音频持久化、用户确认门、与 V0.2 云端 STT Adapter 并存关系）**，由 Lead 批准，明确 V0.2 的 `SttProtocolAdapter`/`OpenAiSttAdapter` 保持不动、本地 Sidecar 作为独立 STT Provider/协议实现（不混入 LLM `ai_provider`）。**本阶段未写 ADR、未改旧 ADR。**
2. **TASK-096 编号**：当前仓库无任何 TASK-096/096-A 记录（§2）；本任务按用户给定名登记为 TASK-096-A，编号归属待 Lead 确认（若有外部 TASK-096 计划，不改其编号，建议挂 096-A 子任务）。
3. **官方 server 默认监听所有接口（`host=""`）**：不可直接当 Sidecar；阶段 2 临时副本必须仅监听 `127.0.0.1`，并用系统连接表验证。另，官方 server 额外暴露 HTTP 页面/大量服务参数，验证期仅本地使用；正式集成需最小化 Sidecar 能力（只 allowlist 必要协议）。
4. **partial/final 协议不完善**：官方 server 的 JSON 只有 `text`、`segment`，无显式 `is_final`；阶段 2 需要定义并记录判断方式（避免把 VAD/固定窗口/中间文本冒充 final）。官方 `online-websocket-client-microphone.py` 的读消息逻辑与当前 server JSON 文本可能不完全同步，且无优雅停止；阶段 2 使用自己的临时客户端采集，不改生产。
5. **真实麦克风/系统输入**：本会话的 Computer Use `systemInput:false`，不能代表用户进行真实麦克风输入；需要用户本人参与测试并口头确认结果（以及环境：默认输入设备、采样率、语速）。在此之前所有识别/中文/离线/性能均不能标 PASS。若只有虚拟机虚拟麦克风/虚拟设备，需标明设备名称，不能冒充真实实体麦克风。
6. **“记录实际音频”与“不持久化原始音频”冲突**：见 §8；需审核决定（建议默认不存音频文件）。
7. **许可证**：首选候选 `apache-2.0` 声明明确于多个层（转换仓库、上游 `pfluo`、PyPI 运行时），但模型卡只给训练子集 12k_hour/测试集等有限信息；训练数据来源、是否包含需额外授权的数据、第三方权重/代码的再分发义务，不能仅凭 Apache-2.0 标签视为全部清晰。**商业使用与再分发前需法律/合规复核并保留 NOTICE/LICENSE**。备选 `zh-int8-2025-06-30` 上游 `yuekai/...` gated 且无 license 元数据 → 暂不选用；其他候选许可证未核实 → 不选用。完整依赖许可证（onnxruntime 之外）阶段 2 安装后审计。
8. **模型下载可用性/完整性**：阶段 2 将实测 release 下载速度与 SHA256（首选旧模型 GitHub API 资产未提供 digest；下载后计算 sha256，并可与 HF LFS 元数据比对，不把未核对的哈希当官方已公布哈希）；若下载失败/资源不可达，标 BLOCKED 并记录，不静默改用镜像。
9. **依赖/版本兼容性**：当前全局只有 numpy 1.26；未安装 sherpa-onnx/websockets/sounddevice；官方示例 server 的 websockets 旧 API 可能需特定版本；阶段 2 在 venv 安装后实测并记录 `pip freeze`；若需改版本/额外依赖会先报告，不修改项目依赖。
10. **性能条件**：当前机器可用内存约 1.8 GB（其他程序占用）；模型加载/CPU 占用会受影响。阶段 2 性能数据需注明当时环境（关闭其他重负载程序），不能把不同条件数据混用；未测前所有数值 UNMEASURED。
11. **数据留存/隐私**：CPU/GPU/模型全本地是目标；阶段 2 要实测无外部网络、无音频文件、日志不记录转写正文（或明确记录策略）。本阶段未运行，不能标记通过。
12. **模型/运行时体积与分发**：候选归档 487.6 MiB（首选）或 126.5 MiB（新中文备选，许可证来源存疑）；运行时压缩 wheel ~47.6 MiB；正式打包策略（是否预置/首次下载/校验/许可证随包）未定，需后续评估并与项目体积预算（当前渲染层 bundle 1907/1910 KB，与此独立）分开考虑。
13. **设备/模型局限**：未验证中文识别准确率、术语准确率、正常/快速语速、短停顿/长句、连续多轮、异常恢复；没有任何 Partial/Final 实测证据；所有须阶段 2 实测。

## 13. 推荐的后续集成方式（仅建议，本阶段不实施）

1. 新增独立 `LocalSttProvider`/Sidecar 适配器，与 V0.2 `SttProtocolAdapter` 的 `OPENAI_STT` 云端适配器并列，**不进入 `ai_provider`**、不修改 `AiStreamAdapter`；模型文件与程序依赖分离（模型在数据目录/可配置模型目录，附版本/SHA256/许可证清单；不把 .onnx 打进 git/仓库）；Python 运行时独立于 Electron/Java 依赖。
2. Sidecar 生命周期：由主进程/本地服务按需启动，**只绑定 127.0.0.1 的随机/固定端口**，带每次启动的本地认证 token（若保留 WebSocket 协议，验证期需先在阶段 2 研究其无认证监听的风险与 mitigation，正式版必须加认证/仅回环）；启动失败/超时/崩溃可观测、可重试、退出时回收（Windows 进程树/Job Object 或 parent watchdog，参考 TASK-092 的 `ICP_PARENT_PID` 模式），不遗留孤儿进程；关闭/删除模型可清理。
3. 音频/隐私：采集在用户显式操作后（可见指示，沿用 V0.2 的录音指示约束）；原始音频只在内存中，不落盘（临时验证也不保存音频文件，除非另行批准）；转写文本默认不持久化（除非使用现有 SAVE 策略经用户选择）；日志不记录音频/转写全文/敏感凭据；用户可随时停止服务。
4. UI 交互：流式 Partial 作为临时显示，Final 进入可编辑草稿；**只有用户确认的文本才提交到现有 AI Gateway**；STT Sidecar 任何失败都回退文字输入；输入不自动发送（与 V0.2 VoiceInput 一致）。
5. 先做阶段 2 临时验证（CPU Windows 真麦克风、中文/术语、性能、离线、Partial/Final、异常恢复）→ 若通过再评估是否值得正式化；GPU 作为独立阶段（环境/驱动要求/性能对比/回退 CPU），不在本阶段承诺。
6. 许可与合规：发布前将模型/运行时/依赖许可证、来源、SHA256、模型卡与 NOTICE 列入清单，商业/再分发前按法务意见处理；任何模型选择变更先更新许可证审查。
7. 验收交互：按用户要求，本任务分阶段；阶段 2 开始前需 Lead 审核本报告与方案，批准后才能下载模型、建 venv、安装轮子、运行真实麦克风测试；不得以本阶段检查替代运行验证。

## 14. 可复现的测试命令（**以下为阶段 2 待审核执行的计划命令，本阶段 NOT RUN**）

> 占位路径 `C:\icp-env\tmp\task096a\` 仅用于隔离；本阶段没有创建 venv/下载模型/运行这些命令。执行前需审核批准；如果实际命令与计划不同，将记录实际执行版本与输出。

```powershell
# 0) 隔离目录（不写入仓库、不改全局 Python）
$ROOT = 'C:\icp-env\tmp\task096a'
New-Item -ItemType Directory -Force -Path $ROOT, "$ROOT\models", "$ROOT\harness" | Out-Null
& py -3.11 -m venv "$ROOT\venv"
$py = "$ROOT\venv\Scripts\python.exe"
& $py -m pip install --no-cache-dir 'sherpa-onnx==2.0.4' 'sherpa-onnx-bin==2.0.4' 'sherpa-onnx-core==2.0.4' websockets sounddevice
& $py -m pip freeze > "$ROOT\freeze.txt"
& $py -c "import sherpa_onnx; print(sherpa_onnx.__version__, sherpa_onnx.__file__)"

# 1) 模型下载（仅首选候选；未执行）
$zip = "$ROOT\sherpa-onnx-streaming-zipformer-bilingual-zh-en-2023-02-20.tar.bz2"
Invoke-WebRequest -Uri 'https://github.com/k2-fsa/sherpa-onnx/releases/download/asr-models/sherpa-onnx-streaming-zipformer-bilingual-zh-en-2023-02-20.tar.bz2' -OutFile $zip -TimeoutSec 1800
Get-FileHash -Algorithm SHA256 $zip | Format-List
tar.exe -xjf $zip -C "$ROOT\models"
Get-ChildItem "$ROOT\models" -Recurse -File | Select-Object FullName,Length

# 2) 启动服务（阶段 2 使用 temp 的 streaming_server 副本并仅把 host='' 改为 host='127.0.0.1'；先 diff 记录）
#    以下参数来自官方文档；如 server 版本参数不同，以 --help 为准并记录
& $py "$ROOT\harness\streaming_server_loopback.py" `
  --encoder "$ROOT\models\sherpa-onnx-streaming-zipformer-bilingual-zh-en-2023-02-20\encoder-epoch-99-avg-1.int8.onnx" `
  --decoder "$ROOT\models\sherpa-onnx-streaming-zipformer-bilingual-zh-en-2023-02-20\decoder-epoch-99-avg-1.onnx" `
  --joiner "$ROOT\models\sherpa-onnx-streaming-zipformer-bilingual-zh-en-2023-02-20\joiner-epoch-99-avg-1.int8.onnx" `
  --tokens "$ROOT\models\sherpa-onnx-streaming-zipformer-bilingual-zh-en-2023-02-20\tokens.txt" `
  --provider cpu --port 6006 --use-endpoint 1
# 另开窗口：
Get-NetTCPConnection -LocalPort 6006 -State Listen | Select-Object LocalAddress,LocalPort,OwningProcess

# 3) 临时客户端（阶段 2 编写并审核；真实麦克风；保留文本/时间戳，不写音频文件）
# & $py "$ROOT\harness\verify_ws_client.py" --server ws://127.0.0.1:6006 --seconds 60
# 并记录 Partial/Final、segment、环境/设备、所有轮次实际文本与问题（不伪造结果）
```

阶段 1 实际执行过的只读检查（可复核，不是上面这些）：`git rev-parse --abbrev-ref HEAD`、`git rev-parse HEAD`、`git status --porcelain --untracked-files=all`、`git ls-remote origin refs/heads/main`、`git grep -n -i 'task-096\|096-a\|local-stt' HEAD`；`Get-CimInstance Win32_OperatingSystem/Win32_Processor/Win32_VideoController/Win32_SoundDevice/Win32_LogicalDisk`；`py -3.11 --version`、`python -m pip --version`、`python -m pip list`、`nvidia-smi`、`Get-PnpDevice -Class AudioEndpoint`；对 GitHub API（repo、release、assets）、PyPI JSON（sherpa-onnx、sherpa-onnx-bin、sherpa-onnx-core、onnxruntime、sounddevice、websockets、numpy）、HuggingFace API（模型元数据/tree/README）和 k2-fsa 文档的 HTTPS 只读查询。原始临时资料在 `C:\icp-env\tmp\`（不是仓库交付物）。

## 15. 第一阶段验收核对（与任务验收标准逐条对照）

| 验收项 | 第一阶段状态 |
|---|---|
| 仓库状态和现有任务编号已检查 | **`[x]` 已执行**：main@`ae4c6a3`，工作区干净；未找到 TASK-096/TASK-096-A（需确认编号归属） |
| sherpa-onnx 官方代码来源已确认 | **`[x]` 已执行**：GitHub/PyPI/官方文档，版本/许可证/预编译资产已查（§3） |
| 项目及模型许可证已分别审查 | **第一阶段候选审查完成；完整依赖许可证待阶段 2**（§4；结论见下） |
| Windows CPU 环境可以启动识别服务 | **NOT TESTED**（未下载/未安装/未运行） |
| 真实麦克风流式识别已验证 | **NOT TESTED** |
| Partial Result 已验证 | **NOT TESTED** |
| Final Result 已验证 | **NOT TESTED** |
| 中文及技术术语识别已测试 | **NOT TESTED** |
| 离线运行已验证 | **NOT TESTED** |
| 音频没有上传云端 | **设计目标；未运行验证 → NOT TESTED**（阶段 2 用回环 + 断网 + 连接表验证） |
| 原始音频没有被持久化 | **设计目标；未运行验证 → NOT TESTED**（阶段 2 文件系统断言；见 §8 记录音频冲突） |
| GPU 状态如实记录 | **`[x]` 已记录：GPU 硬件存在、无 CUDA Toolkit、未验证（NOT VALIDATED）** |
| 技术验证报告已完成 | **第一阶段检查报告已完成（本文件）；完整技术验证（运行证据）未完成** |
| 任务计划和项目状态已同步 | **`[x]` 本轮已同步（见 §16）** |

**总状态：STAGE-1 REVIEW PENDING — 不能标任务 DONE，也不能标任何运行验证 PASS。** 下一步等待审核批准后再进入阶段 2；未获批准不下载模型、不安装依赖、不运行识别、不修改生产代码。

## 16. 本轮同步文档

- `docs/reports/TASK-096-A-LOCAL-STT-VALIDATION.md`（本文件，新增）
- `docs/TASK-PLAN.md`：附录 C 增补 TASK-096-A 第一阶段记录/验证方案（不改 TASK-092/093 或任何旧编号）
- `docs/PROJECT-STATUS.md`：V0.3 区块增补 TASK-096-A 第一阶段状态（等待审核；未下载/未运行）
- `docs/_design-baseline.md`、ADR-001～027、生产代码/依赖/数据库/启动流程：**未修改**
