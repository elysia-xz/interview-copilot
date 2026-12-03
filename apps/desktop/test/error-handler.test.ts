import { afterEach, describe, expect, it, vi } from 'vitest'
import { ERROR_CODES, ERROR_CODE_MESSAGES, describeErrorCode } from '@interview-copilot/shared'
import { ApiError } from '../src/services/http'
import {
  extractFields,
  installGlobalErrorHandlers,
  present,
  scrubSensitive,
  useErrorHandler,
} from '../src/composables/useErrorHandler'

describe('UT-ERR-001 错误码文案表完整性', () => {
  it('每个稳定错误码都有中文文案与建议动作', () => {
    for (const code of ERROR_CODES) {
      const meta = ERROR_CODE_MESSAGES[code]
      expect(meta, `缺少 ${code} 的文案`).toBeTruthy()
      expect(meta.message.length, `${code} 缺少 message`).toBeGreaterThan(0)
      // OK 无需动作，其余都应有建议动作
      if (code !== 'OK') {
        expect(meta.action.length, `${code} 缺少 action`).toBeGreaterThan(0)
      }
    }
  })

  it('文案表不含自造错误码', () => {
    const known = new Set<string>(ERROR_CODES)
    for (const key of Object.keys(ERROR_CODE_MESSAGES)) {
      expect(known.has(key), `${key} 不在 ERROR_CODES 中`).toBe(true)
    }
  })

  it('数量与 ERROR_CODES 一致', () => {
    expect(Object.keys(ERROR_CODE_MESSAGES)).toHaveLength(ERROR_CODES.length)
  })

  it('未登记错误码回退为可读中文', () => {
    const meta = describeErrorCode('NOT_A_REAL_CODE')
    expect(meta.message).toContain('未知错误')
    expect(meta.message).toContain('NOT_A_REAL_CODE')
    expect(meta.retryable).toBe(false)
  })

  it('空 code 也能回退', () => {
    expect(describeErrorCode(undefined).message).toContain('未知错误')
    expect(describeErrorCode(null).message).toContain('未知错误')
  })
})

describe('UT-ERR-001 ApiError 构造与回退', () => {
  it('携带 code/message/details/traceId/status/retryable', () => {
    const error = new ApiError('AI_PROVIDER_RATE_LIMITED', '限流了', {
      details: { retryAfterMs: 1000 },
      traceId: 't-1',
      status: 429,
    })

    expect(error.code).toBe('AI_PROVIDER_RATE_LIMITED')
    expect(error.message).toBe('限流了')
    expect(error.traceId).toBe('t-1')
    expect(error.status).toBe(429)
    expect(error.retryable).toBe(true)
  })

  it('present 优先使用后端 message，并补充建议动作', () => {
    const presented = present(
      new ApiError('CONFIG_KEY_UNAVAILABLE', '该供应商尚未配置 API Key'),
      'banner',
    )

    expect(presented.code).toBe('CONFIG_KEY_UNAVAILABLE')
    expect(presented.message).toBe('该供应商尚未配置 API Key')
    expect(presented.action).toContain('API Key')
    expect(presented.retryable).toBe(false)
    expect(presented.presentation).toBe('banner')
  })

  it('present 对普通 Error 归类为内部错误', () => {
    const presented = present(new Error('boom'))
    expect(presented.code).toBe('COMMON_INTERNAL_ERROR')
    expect(presented.message).toBe('boom')
  })

  it('present 对非 Error 值也不崩', () => {
    expect(present('字符串错误').code).toBe('COMMON_INTERNAL_ERROR')
    expect(present(null).message.length).toBeGreaterThan(0)
  })

  it('extractFields 解析 details.fields', () => {
    const fields = extractFields({ fields: [{ field: 'title', message: '不能为空' }] })
    expect(fields).toEqual([{ field: 'title', message: '不能为空' }])
  })

  it('extractFields 对非法结构返回 undefined', () => {
    expect(extractFields(undefined)).toBeUndefined()
    expect(extractFields({ fields: 'x' })).toBeUndefined()
    expect(extractFields({ fields: [{ message: '缺少 field' }] })).toBeUndefined()
  })

  it('scrubSensitive 过滤密钥形态', () => {
    expect(scrubSensitive('key sk-abcdef123456 invalid')).not.toContain('sk-abcdef123456')
    expect(scrubSensitive('AIzaSyABCDEFGH1234567890')).not.toContain('AIzaSyABCDEFGH1234567890')
    expect(scrubSensitive('Authorization: Bearer abcdefghijklmn')).not.toContain('abcdefghijklmn')
  })

  it('scrubSensitive 截断超长上游报文', () => {
    expect(scrubSensitive('x'.repeat(2000)).length).toBeLessThanOrEqual(500)
  })

  it('scrubSensitive 保留正常中文', () => {
    expect(scrubSensitive('供应商鉴权失败')).toBe('供应商鉴权失败')
  })
})

describe('UT-ERR-002 展示形态', () => {
  it('toast 形态调用通知且带错误码', () => {
    const notify = vi.fn()
    const handler = useErrorHandler(notify)

    handler.present(new ApiError('COMMON_NOT_FOUND', '会话不存在'), 'toast')

    expect(notify).toHaveBeenCalledTimes(1)
    expect(notify.mock.calls[0][0]).toContain('会话不存在')
    expect(notify.mock.calls[0][0]).toContain('COMMON_NOT_FOUND')
    expect(handler.banner.value).toBeNull()
  })

  it('banner 形态写入状态且可重试', () => {
    const handler = useErrorHandler(() => {})

    handler.present(new ApiError('AI_PROVIDER_TIMEOUT', '超时'), 'banner')

    expect(handler.banner.value?.code).toBe('AI_PROVIDER_TIMEOUT')
    expect(handler.canRetry.value).toBe(true)
  })

  it('inline 形态写入字段错误', () => {
    const handler = useErrorHandler(() => {})

    handler.present(
      new ApiError('COMMON_VALIDATION_FAILED', '参数校验失败', {
        details: { fields: [{ field: 'title', message: '不能为空' }] },
      }),
      'inline',
    )

    expect(handler.inline.value?.fields?.[0].field).toBe('title')
  })

  it('不可重试错误 canRetry 为 false', () => {
    const handler = useErrorHandler(() => {})
    handler.present(new ApiError('AI_PROVIDER_AUTH_FAILED', '鉴权失败'), 'banner')
    expect(handler.canRetry.value).toBe(false)
  })

  it('clear 清理 banner 与 inline', () => {
    const handler = useErrorHandler(() => {})
    handler.present(new ApiError('AI_PROVIDER_TIMEOUT', 'x'), 'banner')
    handler.present(new ApiError('COMMON_VALIDATION_FAILED', 'y'), 'inline')

    handler.clear()

    expect(handler.banner.value).toBeNull()
    expect(handler.inline.value).toBeNull()
  })

  it('展示前会脱敏 message', () => {
    const handler = useErrorHandler(() => {})
    const presented = handler.present(
      new ApiError('AI_PROVIDER_AUTH_FAILED', 'Incorrect key sk-abcdef123456'),
      'banner',
    )

    expect(presented.message).not.toContain('sk-abcdef123456')
  })
})

describe('UT-ERR-002 全局兜底', () => {
  afterEach(() => {
    vi.restoreAllMocks()
  })

  it('未处理 Promise rejection 被提示', async () => {
    const notify = vi.fn()
    const seen: string[] = []
    const uninstall = installGlobalErrorHandlers({
      notify,
      onError: (_error, source) => seen.push(source),
    })

    const event = new Event('unhandledrejection') as Event & { reason?: unknown; preventDefault?: () => void }
    event.reason = new ApiError('AI_STREAM_INTERRUPTED', '中断')
    globalThis.dispatchEvent(event)

    expect(notify).toHaveBeenCalledTimes(1)
    expect(notify.mock.calls[0][0]).toContain('AI_STREAM_INTERRUPTED')
    expect(seen).toContain('promise')

    uninstall()
  })

  it('卸载后不再提示', () => {
    const notify = vi.fn()
    const uninstall = installGlobalErrorHandlers({ notify })
    uninstall()

    const event = new Event('unhandledrejection') as Event & { reason?: unknown }
    event.reason = new Error('late')
    globalThis.dispatchEvent(event)

    expect(notify).not.toHaveBeenCalled()
  })
})
