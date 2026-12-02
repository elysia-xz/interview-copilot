/**
 * 前后端共享常量（数值与 docs/_design-baseline.md 逐字一致）。
 *
 * 任何数值变更都必须先改基线，再改此处；契约测试会比对关键值。
 */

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
