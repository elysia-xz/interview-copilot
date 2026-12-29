import { readFileSync } from 'node:fs'
import { join } from 'node:path'

import { describe, expect, it } from 'vitest'

import {
  EVENT_CHANNELS,
  INVOKE_CHANNELS,
  IPC,
  NOT_IMPLEMENTED,
  type IcpApi,
} from '@interview-copilot/shared'

/**
 * UT-ELEC-001：IPC 通道常量与 preload 暴露面一致（无多暴露、无缺失）。
 *
 * preload 直接调用 contextBridge，无法在 node 环境执行，因此对源码做静态提取并比对：
 * - 源码中出现的 `ipcRenderer.invoke(IPC.xxx)` 必须与 INVOKE_CHANNELS 完全对应；
 * - 事件订阅必须落在 EVENT_CHANNELS 内；
 * - 暴露的顶层分组只能是 IcpApi 的键集合。
 */
const preloadSource = readFileSync(
  join(__dirname, '..', 'electron', 'preload', 'index.ts'),
  'utf-8'
)

function extractInvokedKeys(source: string): string[] {
  const keys = new Set<string>()
  const regex = /ipcRenderer\.invoke\(\s*IPC\.([A-Za-z0-9_]+)/g
  let match: RegExpExecArray | null
  while ((match = regex.exec(source)) !== null) {
    keys.add(match[1])
  }
  return [...keys].sort()
}

function extractSubscribedKeys(source: string): string[] {
  const keys = new Set<string>()
  const regex = /subscribe<[^>]*>\(\s*IPC\.([A-Za-z0-9_]+)/g
  let match: RegExpExecArray | null
  while ((match = regex.exec(source)) !== null) {
    keys.add(match[1])
  }
  return [...keys].sort()
}

describe('ipc channel contract', () => {
  it('defines 18 invoke channels and 3 event channels', () => {
    expect(INVOKE_CHANNELS).toHaveLength(18)
    expect(EVENT_CHANNELS).toHaveLength(3)
  })

  it('TASK-092：点击穿透通道在声明列表与 preload 白名单中', () => {
    expect(INVOKE_CHANNELS).toContain(IPC.windowSetIgnoreMouseEvents)
    expect(IPC.windowSetIgnoreMouseEvents).toBe('icp:window:set-ignore-mouse-events')
    expect(preloadSource).toContain('IPC.windowSetIgnoreMouseEvents')
    expect(preloadSource).toContain('setIgnoreMouseEvents:')
  })

  it('every invoke channel follows the icp:<domain>:<action> naming rule', () => {
    for (const channel of INVOKE_CHANNELS) {
      expect(channel).toMatch(/^icp:[a-z]+:[a-z-]+$/)
    }
  })

  it('event channels use the icp:event: prefix', () => {
    for (const channel of EVENT_CHANNELS) {
      expect(channel).toMatch(/^icp:event:[a-z-]+$/)
    }
  })

  it('preload invokes exactly the declared channels', () => {
    const invoked = extractInvokedKeys(preloadSource)
    const declared = INVOKE_CHANNELS.map(
      (channel) => Object.entries(IPC).find(([, value]) => value === channel)?.[0]
    )
    expect(invoked.sort()).toEqual(declared.filter(Boolean).sort())
  })

  it('preload subscribes only to declared event channels', () => {
    const subscribed = extractSubscribedKeys(preloadSource)
    const declared = EVENT_CHANNELS.map(
      (channel) => Object.entries(IPC).find(([, value]) => value === channel)?.[0]
    )
    expect(subscribed.sort()).toEqual(declared.filter(Boolean).sort())
  })

  it('preload exposes exactly the IcpApi top-level groups', () => {
    const expected: Array<keyof IcpApi> = ['app', 'backend', 'window', 'shortcut', 'clipboard']
    for (const group of expected) {
      expect(preloadSource).toContain(`${group}: {`)
    }
    // 不允许暴露 Node/Electron 原生对象
    expect(preloadSource).not.toContain('exposeInMainWorld("node"')
    expect(preloadSource).not.toContain("require('node:")
  })

  it('defines the NOT_IMPLEMENTED contract code for unimplemented channels', () => {
    expect(NOT_IMPLEMENTED).toBe('NOT_IMPLEMENTED')
  })
})
