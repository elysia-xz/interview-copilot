import { describe, expect, it } from 'vitest'

import {
  DEFAULT_BACKEND_PORT,
  BACKEND_PORT_MAX,
  BACKEND_PORT_MIN,
  HEALTH_POLL_INTERVAL_MS,
  HEALTH_POLL_TIMEOUT_MS,
  MAIN_WINDOW_HEIGHT,
  MAIN_WINDOW_MIN_HEIGHT,
  MAIN_WINDOW_MIN_WIDTH,
  MAIN_WINDOW_WIDTH,
  FLOATING_WINDOW_HEIGHT,
  FLOATING_WINDOW_WIDTH,
  FLOATING_OPACITY_DEFAULT,
  FLOATING_OPACITY_MAX,
  FLOATING_OPACITY_MIN,
  DEFAULT_SHORTCUT_TOGGLE_FLOATING,
  DEFAULT_SHORTCUT_QUICK_SEND,
  API_PREFIX,
  TOKEN_HEADER,
  ERROR_CODES,
  SSE_EVENTS,
} from '@interview-copilot/shared'

/**
 * UT-ELEC-002：共享常量与基线 §4/§5/§6.2/§7 数值一致。
 * 任一断言失败都意味着实现偏离了已冻结的基线。
 */
describe('shared constants match baseline', () => {
  it('backend port and fallback range', () => {
    expect(DEFAULT_BACKEND_PORT).toBe(18765)
    expect(BACKEND_PORT_MIN).toBe(18765)
    expect(BACKEND_PORT_MAX).toBe(18774)
  })

  it('health polling parameters', () => {
    expect(HEALTH_POLL_INTERVAL_MS).toBe(250)
    expect(HEALTH_POLL_TIMEOUT_MS).toBe(45_000)
  })

  it('main window geometry', () => {
    expect(MAIN_WINDOW_WIDTH).toBe(1280)
    expect(MAIN_WINDOW_HEIGHT).toBe(820)
    expect(MAIN_WINDOW_MIN_WIDTH).toBe(1024)
    expect(MAIN_WINDOW_MIN_HEIGHT).toBe(680)
  })

  it('floating window geometry and opacity', () => {
    expect(FLOATING_WINDOW_WIDTH).toBe(520)
    expect(FLOATING_WINDOW_HEIGHT).toBe(420)
    expect(FLOATING_OPACITY_MIN).toBe(0.6)
    expect(FLOATING_OPACITY_MAX).toBe(1.0)
    expect(FLOATING_OPACITY_DEFAULT).toBe(0.92)
  })

  it('default shortcuts', () => {
    expect(DEFAULT_SHORTCUT_TOGGLE_FLOATING).toBe('CommandOrControl+Shift+Space')
    expect(DEFAULT_SHORTCUT_QUICK_SEND).toBe('CommandOrControl+Shift+Enter')
  })

  it('api prefix and auth header', () => {
    expect(API_PREFIX).toBe('/api/v1')
    expect(TOKEN_HEADER).toBe('X-ICP-Token')
  })

  it('error codes and sse events', () => {
    // V0.1 的 22 项 + V0.2 新增 7 项（ADR-021/023 + TASK-074 MATCH_NOT_READY + TASK-081 INTERVIEW_SESSION_CLOSED）
    expect(ERROR_CODES).toHaveLength(29)
    expect(ERROR_CODES).toEqual(
      expect.arrayContaining([
        'DOC_UNSUPPORTED_TYPE',
        'DOC_TOO_LARGE',
        'PROFILE_RESUME_NOT_FOUND',
        'PROFILE_PARSE_FAILED',
        'JOB_NOT_FOUND',
        'MATCH_NOT_READY',
        'INTERVIEW_SESSION_CLOSED',
      ]),
    )
    expect(ERROR_CODES).toContain('SECURITY_UNAUTHORIZED')
    expect(ERROR_CODES).toContain('DB_MIGRATION_FAILED')
    expect(SSE_EVENTS).toEqual(['start', 'delta', 'reasoning', 'usage', 'done', 'error'])
  })
})
