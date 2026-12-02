import { BrowserWindow, shell } from 'electron'

/** 允许在系统浏览器打开的外链协议。 */
const ALLOWED_PROTOCOLS = new Set(['http:', 'https:'])

/** 判断 URL 是否为允许外链的 http(s) 地址（拒绝 file:/javascript: 等）。 */
export function isAllowedExternalUrl(rawUrl: string): boolean {
  try {
    const parsed = new URL(rawUrl)
    return ALLOWED_PROTOCOLS.has(parsed.protocol)
  } catch {
    return false
  }
}

/** 在系统浏览器打开外链；不合法时静默拒绝。 */
export function openExternalSafely(rawUrl: string): boolean {
  if (!isAllowedExternalUrl(rawUrl)) {
    return false
  }
  void shell.openExternal(rawUrl)
  return true
}

/**
 * 加固窗口导航（基线 §9.4）：
 * - `window.open` 一律 deny，http(s) 外链转系统浏览器；
 * - `will-navigate` 只允许应用自身 origin（dev 为渲染服务，prod 为 file://）。
 */
export function hardenNavigation(window: BrowserWindow, appOrigin: string | null): void {
  window.webContents.setWindowOpenHandler(({ url }) => {
    if (isAllowedExternalUrl(url)) {
      void shell.openExternal(url)
    }
    return { action: 'deny' }
  })

  window.webContents.on('will-navigate', (event, url) => {
    const isSameOrigin = appOrigin !== null && url.startsWith(appOrigin)
    const isLocalFile = url.startsWith('file://')
    if (!isSameOrigin && !isLocalFile) {
      event.preventDefault()
      if (isAllowedExternalUrl(url)) {
        void shell.openExternal(url)
      }
    }
  })
}
