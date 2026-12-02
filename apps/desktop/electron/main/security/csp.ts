import type { Session } from 'electron'

import { CSP_DEVELOPMENT, CSP_PRODUCTION } from './csp-policy'

const CSP_HEADER = 'Content-Security-Policy'

/**
 * 为所有响应注入 CSP（基线 §9.5）。
 *
 * 生产构建另有 `transformIndexHtml` 在 index.html 写入同样的 CSP（双保险，
 * 覆盖 file:// 场景下 webRequest 可能不触发的情况）。
 */
export function applyContentSecurityPolicy(session: Session, isDev: boolean): void {
  const policy = isDev ? CSP_DEVELOPMENT : CSP_PRODUCTION
  session.webRequest.onHeadersReceived((details, callback) => {
    const headers = { ...(details.responseHeaders ?? {}) }
    headers[CSP_HEADER] = [policy]
    callback({ responseHeaders: headers })
  })
}
