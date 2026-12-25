/**
 * 前后端共享常量（数值与 docs/_design-baseline.md 逐字一致）。
 *
 * 任何数值变更都必须先改基线，再改此处；契约测试会比对关键值。
 */

import type { ErrorCode } from './api'

/** 默认本地服务端口（基线 §4）。 */
export const DEFAULT_BACKEND_PORT = 18765

/** 端口回退范围：18765 被占用时依次尝试 18766–18774（最多 10 次尝试）。 */
export const BACKEND_PORT_FALLBACK_COUNT = 9
export const BACKEND_PORT_MIN = 18765
export const BACKEND_PORT_MAX = 18774

/** 健康检查轮询（基线 §4）。 */
export const HEALTH_POLL_INTERVAL_MS = 250
export const HEALTH_POLL_TIMEOUT_MS = 45_000

/** API 前缀与鉴权头（基线 §7）。 */
export const API_PREFIX = '/api/v1'
export const TOKEN_HEADER = 'X-ICP-Token'
export const TRACE_HEADER = 'X-Trace-Id'

/** 退出流程：shutdown 请求后等待上限（基线 §4）。 */
export const BACKEND_SHUTDOWN_GRACE_MS = 5_000
/** 崩溃自动重启次数与退避（基线 §4）。 */
export const BACKEND_MAX_RESTARTS = 3
export const BACKEND_RESTART_BACKOFF_MS = [2_000, 5_000, 10_000] as const

/** 主窗口尺寸（基线 §5）。 */
export const MAIN_WINDOW_WIDTH = 1280
export const MAIN_WINDOW_HEIGHT = 820
export const MAIN_WINDOW_MIN_WIDTH = 1024
export const MAIN_WINDOW_MIN_HEIGHT = 680

/** 悬浮窗尺寸与透明度（基线 §5）。 */
export const FLOATING_WINDOW_WIDTH = 520
export const FLOATING_WINDOW_HEIGHT = 420
export const FLOATING_WINDOW_MIN_WIDTH = 380
export const FLOATING_WINDOW_MIN_HEIGHT = 260
export const FLOATING_WINDOW_MAX_WIDTH = 900
export const FLOATING_WINDOW_MAX_HEIGHT = 720
export const FLOATING_OPACITY_MIN = 0.6
export const FLOATING_OPACITY_MAX = 1.0
export const FLOATING_OPACITY_DEFAULT = 0.92

/** 全局快捷键默认值（基线 §6.2 设置项）。 */
export const DEFAULT_SHORTCUT_TOGGLE_FLOATING = 'CommandOrControl+Shift+Space'
export const DEFAULT_SHORTCUT_QUICK_SEND = 'CommandOrControl+Shift+Enter'

/** 数据目录名（基线 §4）。 */
export const APP_DATA_DIR_NAME = 'InterviewCopilot'
export const APP_DATA_DIR_NAME_DEV = 'InterviewCopilot-dev'
export const DB_RELATIVE_PATH = 'data/interview-copilot.db'

/** 应用展示版本（与 package.json 保持一致，打包前由脚本校验）。 */
export const APP_VERSION = '0.1.0'

/* ---------------------------------------------------------------------------
 * 错误码 → 中文用户文案（TASK-036，基线 §7.4 / API.md §3.1）
 *
 * 约定：
 * - 键必须是 `ERROR_CODES` 中的稳定码，不得自造；
 * - `message` 面向用户，避免技术黑话；`action` 给出下一步建议；
 * - `retryable` 表示"重试可能成功"（与前端 ApiError.retryable 一致）。
 * ------------------------------------------------------------------------- */
export interface ErrorCodeMeta {
  /** 用户可读的中文说明。 */
  message: string
  /** 建议动作（短句）。 */
  action: string
  /** 是否值得重试。 */
  retryable: boolean
}

export const ERROR_CODE_MESSAGES: Record<ErrorCode, ErrorCodeMeta> = {
  OK: { message: '成功', action: '', retryable: false },
  COMMON_INTERNAL_ERROR: {
    message: '服务内部错误',
    action: '请重试；若持续出现，请查看日志并反馈',
    retryable: true,
  },
  COMMON_VALIDATION_FAILED: {
    message: '参数不合法',
    action: '请检查填写内容后重试',
    retryable: false,
  },
  COMMON_NOT_FOUND: {
    message: '数据不存在',
    action: '可能已被删除，请刷新列表',
    retryable: false,
  },
  COMMON_CONFLICT: {
    message: '数据冲突',
    action: '已被其他操作修改，请刷新后重试',
    retryable: false,
  },
  COMMON_DB_BUSY: {
    message: '本地数据库繁忙',
    action: '请稍后重试',
    retryable: true,
  },
  SECURITY_UNAUTHORIZED: {
    message: '本地服务鉴权失败',
    action: '请重启应用；若仍失败，请查看日志',
    retryable: false,
  },
  SECURITY_FORBIDDEN: {
    message: '请求来源不被允许',
    action: '请通过应用内界面操作',
    retryable: false,
  },
  AI_PROVIDER_NOT_FOUND: {
    message: 'AI 供应商不存在',
    action: '请在「供应商」页重新选择或添加',
    retryable: false,
  },
  AI_PROVIDER_DISABLED: {
    message: 'AI 供应商或模型已禁用',
    action: '请在「供应商」页启用后重试',
    retryable: false,
  },
  AI_PROVIDER_AUTH_FAILED: {
    message: '供应商鉴权失败（API Key 无效或无权限）',
    action: '请检查 API Key 是否正确、是否有该模型权限',
    retryable: false,
  },
  AI_PROVIDER_RATE_LIMITED: {
    message: '供应商限流或配额不足',
    action: '请稍后重试，或检查账户配额',
    retryable: true,
  },
  AI_PROVIDER_TIMEOUT: {
    message: '供应商响应超时',
    action: '请重试；若持续超时，请检查网络',
    retryable: true,
  },
  AI_PROVIDER_CONNECT_FAILED: {
    message: '无法连接供应商',
    action: '请检查网络、代理与 Base URL',
    retryable: true,
  },
  AI_PROVIDER_BAD_RESPONSE: {
    message: '供应商返回异常响应',
    action: '请重试；若持续出现，请检查模型是否支持该能力',
    retryable: false,
  },
  AI_PROVIDER_CONTEXT_TOO_LONG: {
    message: '上下文超出模型限制',
    action: '请缩短问题或减少上下文条数',
    retryable: false,
  },
  AI_STREAM_INTERRUPTED: {
    message: '回答生成中断',
    action: '已生成内容已保留，可重试',
    retryable: true,
  },
  AI_CANCELLED: {
    message: '已取消本次回答',
    action: '可重新发送问题',
    retryable: false,
  },
  CONFIG_KEY_UNAVAILABLE: {
    message: '尚未配置 API Key',
    action: '请在「供应商」页填写 API Key',
    retryable: false,
  },
  CONFIG_CREDENTIAL_WRITE_FAILED: {
    message: 'API Key 保存失败',
    action: '请检查系统凭据服务是否可用后重试',
    retryable: true,
  },
  CONFIG_CREDENTIAL_DELETE_FAILED: {
    message: 'API Key 删除失败',
    action: '请稍后重试',
    retryable: true,
  },
    DOC_UNSUPPORTED_TYPE: {
      message: '不支持的文件类型',
      action: '请上传 PDF、DOCX 或 TXT 文件，或直接粘贴文本',
      retryable: false,
    },
    DOC_TOO_LARGE: {
      message: '文件超出大小限制',
      action: '单个文件请控制在 5 MB 以内，或粘贴关键内容',
      retryable: false,
    },
    PROFILE_RESUME_NOT_FOUND: {
      message: '简历不存在或已被删除',
      action: '请在「个人资料」中重新选择或导入简历',
      retryable: false,
    },
    PROFILE_PARSE_FAILED: {
      message: '文档解析失败',
      action: '若是扫描件或加密文档，请改为粘贴文本',
      retryable: false,
    },
    JOB_NOT_FOUND: {
      message: '岗位不存在或已被删除',
      action: '请在「岗位」中重新选择或导入 JD',
      retryable: false,
    },
    MATCH_NOT_READY: {
      message: '匹配结果尚未生成',
      action: '请在「匹配分析」中点击「开始匹配」',
      retryable: false,
    },
    INTERVIEW_SESSION_CLOSED: {
      message: '面试会话已结束',
      action: '请新建一场面试后继续',
      retryable: false,
    },
  DB_MIGRATION_FAILED: {
    message: '本地数据库升级失败',
    action: '请查看日志并联系支持，勿手动删除数据目录',
    retryable: false,
  },
}

/** 未登记错误码的回退文案。 */
export function describeErrorCode(code: string | undefined | null): ErrorCodeMeta {
  if (code && code in ERROR_CODE_MESSAGES) {
    return ERROR_CODE_MESSAGES[code as ErrorCode]
  }
  return {
    message: `未知错误${code ? `（${code}）` : ''}`,
    action: '请重试；若持续出现，请查看日志',
    retryable: false,
  }
}

/* ------------------------------------------------------------------ *
 * 流式渲染参数（TASK-053）
 *
 * 这些数值直接决定"看起来流不流畅"，因此集中在这里而不是散落在组件里：
 * - `STREAM_FLUSH_CHARS` / `STREAM_FLUSH_INTERVAL_MS`：批量 flush 的阈值；
 *   到达任一阈值才把累积的 delta 写入响应式状态，避免每个 token 触发一次渲染。
 * - `MARKDOWN_RENDER_THROTTLE_MS`：Markdown 重渲染节流（解析 + 高亮 + 清洗较重）。
 * - `AUTO_SCROLL_BOTTOM_THRESHOLD_PX`：距底部多少像素内视为"贴底"，超出则不再自动跟随。
 * ------------------------------------------------------------------ */
export const STREAM_FLUSH_CHARS = 24
export const STREAM_FLUSH_INTERVAL_MS = 50
export const MARKDOWN_RENDER_THROTTLE_MS = 80
export const AUTO_SCROLL_BOTTOM_THRESHOLD_PX = 48

/** 长回答阈值：超过该字符数时启用分段渲染优化（TASK-053）。 */
export const LONG_ANSWER_CHARS = 10_000

/** 生成中占位文案（首字前 / 首字后）。 */
export const STREAM_PENDING_LABEL = '思考中…'
export const STREAM_GENERATING_LABEL = '正在生成…'
