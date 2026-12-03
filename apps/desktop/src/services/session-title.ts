/**
 * 会话标题生成（TASK-039）。
 *
 * 规则（基线 §6.2 / API.md §5.6.1）：
 * - `chat.autoTitle=true` 时，用**首条问题**前 30 个字符作为标题；
 * - 去换行、折叠连续空白、去首尾空白；
 * - 按**字符（码点）**截断，避免把 emoji / 代理对切成乱码；
 * - 空或全空白 → 默认标题「新对话」。
 */

/** 默认标题（与后端 `SessionService.DEFAULT_TITLE` 保持一致）。 */
export const DEFAULT_SESSION_TITLE = '新对话'

/** 自动标题最大字符数（按码点计）。 */
export const AUTO_TITLE_MAX_CHARS = 30

/**
 * 生成自动标题。
 *
 * @param question 首条用户问题
 * @returns 截断后的标题；问题为空时返回默认标题
 */
export function buildAutoTitle(question: string | null | undefined): string {
  if (!question) {
    return DEFAULT_SESSION_TITLE
  }
  // 折叠所有空白（含换行/制表）为单个空格，并去首尾
  const normalized = question.replace(/\s+/g, ' ').trim()
  if (!normalized) {
    return DEFAULT_SESSION_TITLE
  }
  // 按码点截断：Array.from 会把代理对当作一个元素，避免半个 emoji
  const chars = Array.from(normalized)
  if (chars.length <= AUTO_TITLE_MAX_CHARS) {
    return normalized
  }
  return chars.slice(0, AUTO_TITLE_MAX_CHARS).join('')
}

/**
 * 判断当前标题是否仍是"默认"（可被自动标题覆盖）。
 *
 * 空串、`新对话`、`新会话` 都视为默认；其它视为用户自定义（含后端自动生成过的）。
 */
export function isDefaultTitle(title: string | null | undefined): boolean {
  if (title == null) {
    return true
  }
  const trimmed = title.trim()
  return trimmed === '' || trimmed === DEFAULT_SESSION_TITLE || trimmed === '新会话'
}

/** 字符串的码点长度（用于测试与 UI 计数）。 */
export function charLength(text: string): number {
  return Array.from(text).length
}
