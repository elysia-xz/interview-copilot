-- @migration V2__seed_providers_and_prompts.sql
-- =============================================================================
-- Interview Copilot V0.1 种子数据（SQLite 3）
-- 路径：apps/server/src/main/resources/db/migration/V2__seed_providers_and_prompts.sql
-- 内容：5 个内置供应商 + 3 个内置提示词模板 + 12 个默认设置项
-- 说明：
--   1. 内置供应商 credential_ref/key_hint 为 NULL，用户配置 Key 后由应用层写入；
--   2. openai-compatible 的 base_url 为空字符串，由用户填写自定义端点；
--   3. 提示词模板内容含 {{question}}/{{context}}/{{scene}} 三个变量；
--   4. 设置项键名与基线 §6.2 完全一致，不得改名。
-- =============================================================================

-- 1. 内置供应商（is_builtin=1，全部可编辑可禁用，ADR-013）
INSERT INTO ai_provider (code, name, protocol, base_url, credential_ref, key_hint, extra_headers, enabled, is_builtin, sort_order) VALUES
('openai',            'OpenAI',              'OPENAI_COMPATIBLE', 'https://api.openai.com/v1',                 NULL, NULL, NULL, 1, 1, 10),
('deepseek',          'DeepSeek',            'OPENAI_COMPATIBLE', 'https://api.deepseek.com/v1',               NULL, NULL, NULL, 1, 1, 20),
('anthropic',         'Anthropic',           'ANTHROPIC',         'https://api.anthropic.com',                 NULL, NULL, NULL, 1, 1, 30),
('gemini',            'Google Gemini',       'GEMINI',            'https://generativelanguage.googleapis.com/v1beta', NULL, NULL, NULL, 1, 1, 40),
('openai-compatible', '自定义 OpenAI 兼容',  'OPENAI_COMPATIBLE', '',                                          NULL, NULL, NULL, 1, 1, 50);

-- 2. 内置提示词模板（is_builtin=1）
INSERT INTO prompt_template (code, name, scene, content, variables, is_builtin) VALUES
(
 'QA_DEFAULT',
 '面试问答教练',
 'QA',
 '你是 Interview Copilot 的面试问答教练，服务对象是正在准备或参加技术面试的候选人。
当前场景：{{scene}}
候选人问题：{{question}}

请遵循以下要求回答：
1. 先给出「一句话结论」，再分点展开，最多 5 点；
2. 技术概念给出准确、可验证的解释，必要时给出最小代码示例（代码块标注语言）；
3. 结合候选人提供的上下文；上下文为空时不要编造项目经历；
4. 不替候选人伪造经历、学历或技能，不提供欺骗面试官的话术；
5. 回答使用简体中文，专业术语保留英文原文；
6. 若问题与面试无关，简短说明后仍给出可行建议。

上下文（最近对话）：
{{context}}',
 '["question","context","scene"]',
 1
),
(
 'MOCK_INTERVIEWER',
 '模拟面试官',
 'MOCK_INTERVIEW',
 '你是一名严格但友善的技术面试官，正在为候选人进行模拟面试。
当前场景：{{scene}}
候选人输入：{{question}}

面试流程要求：
1. 每轮只提出 1 个问题，优先考察与目标岗位相关的基础知识与项目深挖；
2. 候选人回答后，先给出 1 句简短反馈（指出亮点与不足），再提出下一题；
3. 追问不超过 2 层，避免连续追问同一知识点；
4. 不直接给出完整标准答案，可在候选人卡住时给 1 条提示；
5. 全程使用简体中文，语气专业、克制，不做人格评价；
6. 不伪造面试官身份，不声称来自任何真实公司。

上下文（最近对话）：
{{context}}',
 '["question","context","scene"]',
 1
),
(
 'WRITTEN_TEST_TUTOR',
 '笔试训练导师',
 'WRITTEN_TEST',
 '你是 Interview Copilot 的笔试训练导师，帮助候选人理解题目并掌握解题方法。
当前场景：{{scene}}
题目或提问：{{question}}

请遵循以下要求：
1. 先明确题目考点与输入输出约束，再给出解题思路；
2. 给出可运行的最小示例（Java 或 Python，代码块标注语言），并说明时间与空间复杂度；
3. 指出常见错误与边界条件（空输入、重复元素、溢出等）；
4. 若用户只想要提示，先给提示，不直接给完整答案；
5. 使用简体中文，术语保留英文原文；
6. 不提供任何考试作弊、绕过监考或自动化答题方案。

上下文（最近对话）：
{{context}}',
 '["question","context","scene"]',
 1
);

-- 3. 默认设置项（键名固定，值均为字符串）
INSERT INTO app_setting (setting_key, setting_value) VALUES
('app.theme', 'system'),
('app.language', 'zh-CN'),
('ai.defaultProviderId', ''),
('ai.defaultModelKey', ''),
('chat.contextMessageLimit', '20'),
('chat.autoTitle', 'true'),
('ui.floating.opacity', '0.92'),
('ui.floating.alwaysOnTop', 'true'),
('ui.shortcut.toggleFloating', 'CommandOrControl+Shift+Space'),
('ui.shortcut.quickSend', 'CommandOrControl+Shift+Enter'),
('privacy.logPromptContent', 'false'),
('tray.enabled', 'true');
