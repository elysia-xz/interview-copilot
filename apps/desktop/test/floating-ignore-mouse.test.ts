import { beforeEach, describe, expect, it, vi } from 'vitest'

/**
 * UT-WIN-003（TASK-092）：主进程悬浮窗点击穿透状态。
 *
 * 用最小 Electron mock 验证：未创建窗口时只记录状态（applied=false），创建/显示时套用；
 * setFloatingIgnoreMouseEvents(false) 调用 setIgnoreMouseEvents(false) 恢复；仅操作悬浮窗。
 * 真实 Windows 系统级点击穿透行为无法在 jsdom 验证 → 人工验收清单（TASK-092）。
 */
const h = vi.hoisted(() => {
  const win: Record<string, ReturnType<typeof vi.fn>> = {
    isDestroyed: vi.fn(() => false),
    isVisible: vi.fn(() => true),
    setIgnoreMouseEvents: vi.fn(),
    setOpacity: vi.fn(),
    setAlwaysOnTop: vi.fn(),
    loadFile: vi.fn(() => Promise.resolve()),
    loadURL: vi.fn(() => Promise.resolve()),
    on: vi.fn(),
    once: vi.fn(),
    removeAllListeners: vi.fn(),
    show: vi.fn(),
    hide: vi.fn(),
    focus: vi.fn(),
    setTitle: vi.fn(),
    getSize: vi.fn(() => [520, 420]),
    getPosition: vi.fn(() => [0, 0]),
    destroy: vi.fn(),
  }
  const workArea = { x: 0, y: 0, width: 1920, height: 1040 }
  return { win, workArea }
})

vi.mock('electron', () => ({
  // 必须是可 new 的普通函数：构造函数返回 h.win（代替真实 BrowserWindow 实例）
  BrowserWindow: vi.fn(function () {
    return h.win
  }),
  screen: {
    getPrimaryDisplay: () => ({ workArea: h.workArea }),
    getAllDisplays: () => [{ workArea: h.workArea }],
  },
}))

vi.mock('../electron/main/store/window-state', () => ({
  loadFloatingBounds: () => null,
  saveFloatingBounds: vi.fn(),
}))

describe('UT-WIN-003 悬浮窗点击穿透状态（主进程）', () => {
  beforeEach(() => {
    vi.resetModules()
    h.win.isDestroyed.mockReturnValue(false)
    h.win.isVisible.mockReturnValue(true)
    for (const value of Object.values(h.win)) {
      value.mockClear()
    }
  })

  it('未创建时只记录状态；创建时套用；随后可恢复', async () => {
    const mod = await import('../electron/main/windows/floating-window')
    expect(mod.floatingWindowState()).toMatchObject({ exists: false, ignoreMouseEvents: false })

    expect(mod.setFloatingIgnoreMouseEvents(true)).toBe(false)
    expect(h.win.setIgnoreMouseEvents).not.toHaveBeenCalled()
    expect(mod.floatingWindowState().ignoreMouseEvents).toBe(true)

    const created = mod.createFloatingWindow()
    expect(created).toBe(h.win)
    expect(h.win.setIgnoreMouseEvents).toHaveBeenCalledWith(true)

    expect(mod.setFloatingIgnoreMouseEvents(false)).toBe(true)
    expect(h.win.setIgnoreMouseEvents).toHaveBeenLastCalledWith(false)
    expect(mod.floatingWindowState()).toMatchObject({ exists: true, ignoreMouseEvents: false })

    expect(mod.setFloatingIgnoreMouseEvents(true)).toBe(true)
    expect(h.win.setIgnoreMouseEvents).toHaveBeenLastCalledWith(true)
  })

  it('再次创建返回同一窗口（单实例）；隐藏后再显示时重新套用穿透状态', async () => {
    const mod = await import('../electron/main/windows/floating-window')
    mod.createFloatingWindow()
    mod.setFloatingIgnoreMouseEvents(true)

    expect(mod.createFloatingWindow()).toBe(h.win)
    expect(h.win.setIgnoreMouseEvents).toHaveBeenCalledWith(true)

    h.win.setIgnoreMouseEvents.mockClear()
    h.win.isVisible.mockReturnValue(false)
    mod.toggleFloatingWindow()
    expect(h.win.show).toHaveBeenCalled()
    expect(h.win.setIgnoreMouseEvents).toHaveBeenCalledWith(true)

    // 不持久化：状态快照里是内存状态，没有写设置文件
    expect(mod.floatingWindowState().ignoreMouseEvents).toBe(true)
  })

  it('销毁后 exists=false；重建时仍按当前内存状态套用', async () => {
    const mod = await import('../electron/main/windows/floating-window')
    mod.createFloatingWindow()
    mod.setFloatingIgnoreMouseEvents(true)
    mod.destroyFloatingWindow()
    expect(h.win.removeAllListeners).toHaveBeenCalledWith('close')
    expect(h.win.destroy).toHaveBeenCalled()
    expect(mod.floatingWindowState().exists).toBe(false)

    h.win.setIgnoreMouseEvents.mockClear()
    mod.createFloatingWindow()
    expect(h.win.setIgnoreMouseEvents).toHaveBeenCalledWith(true)
  })
})
