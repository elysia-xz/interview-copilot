## 变更摘要

<!-- 一句话说明本 PR 做了什么 -->

## 关联任务

- Refs: TASK-0xx

## 变更类型

- [ ] feat（新功能）
- [ ] fix（缺陷修复）
- [ ] refactor（重构，无行为变化）
- [ ] test（测试）
- [ ] docs（文档）
- [ ] chore / build / ci（工程）

## 验证方式（必填：命令 + 实际结果）

```powershell
# 示例
npm.cmd run lint
npm.cmd run typecheck
```

**实际结果**：

<!-- 粘贴关键输出或结论；未执行的测试必须写 NOT RUN 与原因 -->

## 红线自查（必填）

- [ ] 未实现隐藏 AI 使用 / 伪装作答 / 欺骗考官
- [ ] 未实现规避监考、对抗录屏或屏幕共享（未启用 `setContentProtection`）
- [ ] 未实现后台截屏、OCR 窃题、进程注入、模拟键鼠
- [ ] 无 API Key 明文进入前端 / 数据库 / 日志
- [ ] AI 输出经 DOMPurify 清洗后渲染

## 截图 / 录屏（Electron 或 UI 变更必填）

<!-- 附上主窗口/悬浮窗截图；无 UI 变更写 N/A -->

## 风险与回滚

- **风险**：
- **回滚方式**：`git revert <commit>` / 恢复数据文件 / 重装旧版

## 审查清单

- [ ] 实现与任务卡验收标准逐条对应
- [ ] 未超出任务范围
- [ ] 基线常量（端口/路径/错误码/SSE/IPC/表名）一致
- [ ] 数据库变更经 Flyway，未改历史迁移脚本
- [ ] 新增逻辑有测试且实际通过
- [ ] 受影响的文档已更新（TASK-PLAN / PROJECT-STATUS）
