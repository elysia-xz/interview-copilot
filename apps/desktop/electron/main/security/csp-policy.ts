/**
 * CSP 策略常量（基线 §9.5）。
 *
 * 单独成文件、不依赖 Electron API，便于构建配置（transformIndexHtml）与运行时共用。
 */

/** 生产 CSP：与基线 §9.5 逐字一致。 */
export const CSP_PRODUCTION = [
  "default-src 'self'",
  "script-src 'self'",
  "style-src 'self' 'unsafe-inline'",
  "img-src 'self' data:",
  "font-src 'self' data:",
  "connect-src 'self' http://127.0.0.1:*",
  "object-src 'none'",
  "frame-src 'none'",
  "base-uri 'none'",
].join('; ')

/** 开发 CSP：仅放宽 connect-src 以支持 Vite HMR（仍禁止远程脚本）。 */
export const CSP_DEVELOPMENT = [
  "default-src 'self'",
  "script-src 'self' 'unsafe-inline'",
  "style-src 'self' 'unsafe-inline'",
  "img-src 'self' data:",
  "font-src 'self' data:",
  "connect-src 'self' http://127.0.0.1:* ws://127.0.0.1:* http://localhost:* ws://localhost:*",
  "object-src 'none'",
  "frame-src 'none'",
  "base-uri 'none'",
].join('; ')
