import { app } from 'electron'
import { existsSync, mkdirSync, readFileSync, writeFileSync } from 'node:fs'
import { join } from 'node:path'

import { MAIN_WINDOW_HEIGHT, MAIN_WINDOW_WIDTH } from '@interview-copilot/shared'

/** 主窗口几何状态（基线 §5：退出重启后恢复）。 */
export interface WindowState {
  width: number
  height: number
  x?: number
  y?: number
  isMaximized: boolean
}

const DEFAULT_STATE: WindowState = {
  width: MAIN_WINDOW_WIDTH,
  height: MAIN_WINDOW_HEIGHT,
  isMaximized: false,
}

const MIN_VISIBLE = 80

function stateFile(): string {
  return join(app.getPath('userData'), 'window-state.json')
}

function isFiniteNumber(value: unknown): value is number {
  return typeof value === 'number' && Number.isFinite(value)
}

/** 读取状态：文件缺失/损坏/字段非法时回退默认值，绝不抛错。 */
export function loadWindowState(): WindowState {
  const file = stateFile()
  if (!existsSync(file)) {
    return { ...DEFAULT_STATE }
  }
  try {
    const raw = JSON.parse(readFileSync(file, 'utf-8')) as Partial<WindowState>
    const state: WindowState = { ...DEFAULT_STATE }
    if (isFiniteNumber(raw.width) && isFiniteNumber(raw.height)) {
      state.width = Math.round(raw.width)
      state.height = Math.round(raw.height)
    }
    if (isFiniteNumber(raw.x) && isFiniteNumber(raw.y)) {
      state.x = Math.round(raw.x)
      state.y = Math.round(raw.y)
    }
    state.isMaximized = raw.isMaximized === true
    return state
  } catch {
    // 损坏文件不阻塞启动
    return { ...DEFAULT_STATE }
  }
}

/** 写入状态（调用方负责节流）。 */
export function saveWindowState(state: WindowState): void {
  try {
    const file = stateFile()
    mkdirSync(join(file, '..'), { recursive: true })
    writeFileSync(file, JSON.stringify(state, null, 2), 'utf-8')
  } catch {
    // 写盘失败不影响运行；下次启动用默认几何
  }
}

/**
 * 校正到可见区域：窗口完全落在屏幕外时丢弃坐标（由 Electron 居中），
 * 避免多显示器拔插后窗口"消失"。
 */
export function sanitizeState(
  state: WindowState,
  workAreas: Array<{ x: number; y: number; width: number; height: number }>
): WindowState {
  const next = { ...state }
  if (next.x === undefined || next.y === undefined) {
    return next
  }
  const visible = workAreas.some(
    (area) =>
      next.x! + MIN_VISIBLE < area.x + area.width &&
      next.x! + next.width > area.x + MIN_VISIBLE &&
      next.y! + MIN_VISIBLE < area.y + area.height &&
      next.y! + next.height > area.y + MIN_VISIBLE
  )
  if (!visible) {
    delete next.x
    delete next.y
  }
  return next
}

/** 生成带节流的保存器（默认 300ms，避免拖动时频繁写盘）。 */
export function createWindowStateSaver(delayMs = 300): (state: WindowState) => void {
  let timer: NodeJS.Timeout | undefined
  let pending: WindowState | undefined
  return (state: WindowState) => {
    pending = state
    if (timer) {
      clearTimeout(timer)
    }
    timer = setTimeout(() => {
      if (pending) {
        saveWindowState(pending)
      }
      timer = undefined
      pending = undefined
    }, delayMs)
    if (typeof timer.unref === 'function') {
      timer.unref()
    }
  }
}
