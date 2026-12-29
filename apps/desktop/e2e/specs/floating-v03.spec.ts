import { expect, test } from '@playwright/test'

import { launchApp, waitFor, type LaunchedApp } from '../fixtures/app'

/**
 * TASK-092（V0.3 技术验证）悬浮窗：点击穿透 IPC、单实例隐藏/恢复、拖拽区与主窗口关闭后的独立生命周期。
 *
 * 说明：真实鼠标拖动、真实系统级点击穿透（鼠标点击真正穿过窗口）属于 Windows 人工验收项，
 * 自动化只能验证 IPC 契约、DOM 拖拽区标记/计算样式与窗口生命周期。
 */
test.describe('E2E-V03 悬浮窗技术验证', () => {
  let launched: LaunchedApp | null = null

  test.afterEach(async () => {
    if (launched) {
      try {
        await launched.close()
      } catch {
        // 测试内可能已主动关闭主窗口
      }
      launched = null
    }
  })

  function callWindow<T>(page: LaunchedApp['page'], method: string, payload?: unknown): Promise<T> {
    return page.evaluate(
      async ({ name, arg }) => {
        const api = (globalThis as unknown as {
          icp?: { window?: Record<string, (input?: unknown) => Promise<unknown>> }
        }).icp
        return await api!.window![name]!(arg)
      },
      { name: method, arg: payload },
    ) as Promise<T>
  }

  async function windowSnapshot(app: LaunchedApp['app']) {
    return app.evaluate(({ BrowserWindow }) =>
      BrowserWindow.getAllWindows().map((window) => ({
        url: window.webContents.getURL(),
        visible: window.isVisible(),
        bounds: window.getBounds(),
      })),
    )
  }

  async function floatingPage(app: LaunchedApp['app']) {
    return waitFor(async () => {
      for (const candidate of app.windows()) {
        if (!candidate.isClosed() && candidate.url().includes('#/floating')) {
          return candidate
        }
      }
      return null
    })
  }

  test('E2E-V03-001 单实例与隐藏/恢复：多次 toggle 不会生成重复悬浮窗；拖拽区 DOM/CSS 存在', async () => {
    launched = await launchApp()
    const { app, page } = launched

    // 4 次 toggle：显示 → 隐藏 → 显示 → 隐藏，悬浮窗始终只有一个
    for (const expectedVisible of [true, false, true, false]) {
      const result = await callWindow<{ visible: boolean }>(page, 'toggleFloating')
      expect(result.visible).toBe(expectedVisible)
      // 新建/恢复后 webContents 的 URL 可能还没切到 #/floating（loadFile 异步）
      await waitFor(async () => {
        const snapshot = await windowSnapshot(app)
        return snapshot.some((w) => w.url.includes('#/floating')) ? true : null
      })
      const snapshot = await windowSnapshot(app)
      expect(snapshot.filter((w) => w.url.includes('#/floating'))).toHaveLength(1)
      expect(snapshot.some((w) => !w.url.includes('#/floating') && !w.url.includes('splash.html'))).toBe(
        true,
      )
    }

    // 再次显示：同一窗口恢复（隐藏不销毁）
    expect((await callWindow<{ visible: boolean }>(page, 'toggleFloating')).visible).toBe(true)
    const floating = await floatingPage(app)
    await floating.waitForLoadState('domcontentloaded')

    const drag = await floating.evaluate(() => {
      const read = (el: Element | null): string => {
        if (!el) return ''
        const style = getComputedStyle(el)
        return style.getPropertyValue('-webkit-app-region') || style.getPropertyValue('app-region')
      }
      const toolbar = document.querySelector('.floating-toolbar')
      const button = toolbar?.querySelector('button') ?? null
      const input = document.querySelector('.floating-input')
      return { toolbar: read(toolbar), button: read(button), input: read(input) }
    })
    expect(drag.toolbar).toBe('drag')
    expect(drag.button).toBe('no-drag')
    expect(drag.input).toBe('no-drag')
  })

  test('E2E-V03-002 点击穿透 IPC：仅作用于悬浮窗、boolean 校验、可恢复；未创建时记录状态', async () => {
    launched = await launchApp()
    const { app, page } = launched

    // 悬浮窗未创建：ok + applied:false（仅记录，创建时套用）
    const before = await callWindow<{ ok: boolean; ignore: boolean; applied: boolean; target: string }>(
      page,
      'setIgnoreMouseEvents',
      { ignore: true },
    )
    expect(before).toMatchObject({ ok: true, ignore: true, applied: false, target: 'floating' })

    expect((await callWindow<{ visible: boolean }>(page, 'toggleFloating')).visible).toBe(true)
    await floatingPage(app)

    // 已创建：applied true，再恢复 false
    const on = await callWindow<{ ok: boolean; ignore: boolean; applied: boolean; target: string }>(
      page,
      'setIgnoreMouseEvents',
      { ignore: true },
    )
    expect(on).toMatchObject({ ok: true, ignore: true, applied: true, target: 'floating' })
    const off = await callWindow<{ ok: boolean; ignore: boolean; applied: boolean; target: string }>(
      page,
      'setIgnoreMouseEvents',
      { ignore: false },
    )
    expect(off).toMatchObject({ ok: true, ignore: false, applied: true, target: 'floating' })

    // 入参校验：非 boolean 拒绝，不抛未捕获异常
    const badShape = await callWindow<{ ok: boolean; code?: string }>(page, 'setIgnoreMouseEvents', {})
    expect(badShape).toMatchObject({ ok: false, code: 'INVALID_ARGUMENT' })
    const badType = await callWindow<{ ok: boolean; code?: string }>(page, 'setIgnoreMouseEvents', {
      ignore: 'yes',
    })
    expect(badType).toMatchObject({ ok: false, code: 'INVALID_ARGUMENT' })

    // 只影响悬浮窗：主窗口仍在、仍是两个窗口
    const snapshot = await windowSnapshot(app)
    expect(snapshot).toHaveLength(2)
    expect(snapshot.filter((w) => w.url.includes('#/floating'))).toHaveLength(1)
  })

  test('E2E-V03-003 主窗口关闭后悬浮窗存活，可从悬浮窗重新打开主窗口（独立生命周期）', async () => {
    launched = await launchApp()
    const { app, page } = launched

    expect((await callWindow<{ visible: boolean }>(page, 'toggleFloating')).visible).toBe(true)
    const floating = await floatingPage(app)
    await floating.waitForLoadState('domcontentloaded')

    // 关闭主窗口（与标题栏关闭按钮同一 IPC）
    await callWindow(page, 'close').catch(() => undefined)
    await expect
      .poll(async () => {
        const snapshot = await windowSnapshot(app)
        return snapshot.some((w) => !w.url.includes('#/floating')) ? 1 : 0
      })
      .toBe(0)

    // 应用仍存活，悬浮窗仍可见
    const alive = await windowSnapshot(app)
    expect(alive.filter((w) => w.url.includes('#/floating'))).toHaveLength(1)
    expect(alive.find((w) => w.url.includes('#/floating'))?.visible).toBe(true)

    // 悬浮窗的「打开主窗口」→ 主窗口被重新创建
    await callWindow(floating, 'openMain')
    await expect
      .poll(async () => {
        const snapshot = await windowSnapshot(app)
        return snapshot.filter((w) => !w.url.includes('#/floating')).length
      })
      .toBeGreaterThanOrEqual(1)
    const reopened = await windowSnapshot(app)
    expect(reopened.filter((w) => w.url.includes('#/floating'))).toHaveLength(1)
  })
})
