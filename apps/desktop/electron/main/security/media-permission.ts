import type { Session } from 'electron'

/**
 * 麦克风权限处理（TASK-086 / ADR-025 §2.5 / ADR-026 §2.4）。
 *
 * 最小化放行范围：
 * - 只允许 `media` 权限，且只允许音频（不含摄像头/视频）；
 * - 只允许应用自身源：生产为本地 `file://` 渲染页，开发为 electron-vite 渲染服务 origin；
 * - 其他一切权限（通知、地理位置、剪贴板读取、摄像头…）全部拒绝。
 *
 * 录音入口只存在于用户显式点击后的语音输入组件；关闭语音输入时不会触发权限请求。
 */
export function isOwnAppOrigin(
  rawUrl: string | null | undefined,
  isDev: boolean,
  devRendererUrl?: string,
): boolean {
  if (!rawUrl) {
    return false
  }
  let parsed: URL
  try {
    parsed = new URL(rawUrl)
  } catch {
    return false
  }
  if (parsed.protocol === 'file:') {
    return true
  }
  if (!isDev) {
    return false
  }
  const devUrl = devRendererUrl ?? process.env.ELECTRON_RENDERER_URL
  if (!devUrl) {
    return false
  }
  try {
    const dev = new URL(devUrl)
    return parsed.origin === dev.origin
  } catch {
    return false
  }
}

/**
 * 是否为纯音频的 media 请求。`details.mediaTypes` 若包含 video 一律拒绝
 * （例如同时请求摄像头+麦克风的组合）。
 */
export function isAudioOnlyMediaRequest(mediaTypes?: string[] | null): boolean {
  if (!mediaTypes || mediaTypes.length === 0) {
    return true
  }
  return mediaTypes.every((type) => type === 'audio')
}

/** 安装权限请求/检查处理器（挂到 session.defaultSession 上）。 */
export function installMediaPermissionHandlers(session: Session, isDev: boolean): void {
  session.setPermissionRequestHandler((webContents, permission, callback, details) => {
    const url = webContents?.getURL?.() ?? ''
    const mediaTypes = (details as { mediaTypes?: string[] } | undefined)?.mediaTypes
    callback(
      permission === 'media' &&
        isOwnAppOrigin(url, isDev) &&
        isAudioOnlyMediaRequest(mediaTypes),
    )
  })
  session.setPermissionCheckHandler((_webContents, permission, requestingOrigin) => {
    return permission === 'media' && isOwnAppOrigin(requestingOrigin, isDev)
  })
}
