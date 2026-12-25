import { describe, expect, it, vi } from 'vitest'
import {
  installMediaPermissionHandlers,
  isAudioOnlyMediaRequest,
  isOwnAppOrigin,
} from '../electron/main/security/media-permission'

/** UT-SEC-VOICE-001：麦克风权限最小化（TASK-086）。 */
describe('UT-SEC-VOICE-001 麦克风权限处理器', () => {
  it('只把 file:// 或开发渲染服务自身源当成本应用源', () => {
    expect(isOwnAppOrigin('file:///C:/app/renderer/index.html', false)).toBe(true)
    expect(isOwnAppOrigin('https://evil.example.com/', false)).toBe(false)
    expect(isOwnAppOrigin('http://localhost:5173/', false)).toBe(false)
    expect(isOwnAppOrigin('http://localhost:5173/', true, 'http://localhost:5173')).toBe(true)
    expect(isOwnAppOrigin('http://localhost:5174/', true, 'http://localhost:5173')).toBe(false)
    expect(isOwnAppOrigin('file:///C:/x', true, 'http://localhost:5173')).toBe(true)
    expect(isOwnAppOrigin('not a url', true, 'http://localhost:5173')).toBe(false)
    expect(isOwnAppOrigin(null, true, 'http://localhost:5173')).toBe(false)
  })

  it('只接受纯音频 media 请求，摄像头/混合请求被拒绝', () => {
    expect(isAudioOnlyMediaRequest(undefined)).toBe(true)
    expect(isAudioOnlyMediaRequest([])).toBe(true)
    expect(isAudioOnlyMediaRequest(['audio'])).toBe(true)
    expect(isAudioOnlyMediaRequest(['video'])).toBe(false)
    expect(isAudioOnlyMediaRequest(['audio', 'video'])).toBe(false)
  })

  it('权限请求：仅 media + 自身源 + 纯音频才回调 true', () => {
    let requestHandler: ((wc: unknown, permission: string, cb: (granted: boolean) => void, details?: unknown) => void) | null = null
    let checkHandler: ((wc: unknown, permission: string, origin: string) => boolean) | null = null
    const fakeSession = {
      setPermissionRequestHandler: (handler: typeof requestHandler) => {
        requestHandler = handler
      },
      setPermissionCheckHandler: (handler: typeof checkHandler) => {
        checkHandler = handler
      },
    }
    installMediaPermissionHandlers(fakeSession as never, false)

    const own = { getURL: () => 'file:///C:/app/renderer/index.html' }
    const evil = { getURL: () => 'https://evil.example.com/' }

    expect(requestHandler!(own, 'media', () => {}, { mediaTypes: ['audio'] })).toBeUndefined()
    const grantOwn = vi.fn()
    requestHandler!(own, 'media', grantOwn, { mediaTypes: ['audio'] })
    expect(grantOwn).toHaveBeenCalledWith(true)

    const denyVideo = vi.fn()
    requestHandler!(own, 'media', denyVideo, { mediaTypes: ['audio', 'video'] })
    expect(denyVideo).toHaveBeenCalledWith(false)

    const denyOther = vi.fn()
    requestHandler!(own, 'notifications', denyOther, { mediaTypes: ['audio'] })
    expect(denyOther).toHaveBeenCalledWith(false)

    const denyEvil = vi.fn()
    requestHandler!(evil, 'media', denyEvil, { mediaTypes: ['audio'] })
    expect(denyEvil).toHaveBeenCalledWith(false)

    expect(checkHandler!(own, 'media', 'file://')).toBe(true)
    expect(checkHandler!(own, 'media', 'https://evil.example.com')).toBe(false)
    expect(checkHandler!(own, 'notifications', 'file://')).toBe(false)
  })
})
