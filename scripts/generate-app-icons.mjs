/**
 * 生成应用图标（TASK-052 定稿）。
 *
 * 产物（均为**纯代码生成**，可复现、可审查）：
 * - `apps/desktop/resources/icon.png`（256×256，主窗口/关于页）
 * - `apps/desktop/resources/tray.png`（32×32，托盘）
 * - `apps/desktop/resources/icon.ico`（16/32/48/64/128/256 多尺寸，安装包与窗口图标）
 *
 * 设计：圆角蓝底 + 两条白色文本行（与产品名一致，**不伪装其他应用**）。
 * 不引入任何图像处理依赖，只用 Node 内置 zlib。
 *
 * 用法：node scripts/generate-app-icons.mjs
 */

import { deflateSync } from 'node:zlib'
import { mkdirSync, writeFileSync } from 'node:fs'
import { dirname, join, resolve } from 'node:path'
import { fileURLToPath } from 'node:url'

const __dirname = dirname(fileURLToPath(import.meta.url))
const ROOT = resolve(__dirname, '..')
const RESOURCES = join(ROOT, 'apps', 'desktop', 'resources')

const BG = [43, 108, 245, 255]
const FG = [255, 255, 255, 255]

/** 圆角半径随尺寸等比缩放（避免小尺寸下圆角吃满）。 */
function radiusFor(size) {
  return Math.max(2, Math.round(size * 0.22))
}

function inRoundedRect(x, y, size, radius) {
  const insideX = x >= radius && x < size - radius
  const insideY = y >= radius && y < size - radius
  if (insideX || insideY) {
    return true
  }
  const cx = x < radius ? radius - 1 - x : x - (size - radius)
  const cy = y < radius ? radius - 1 - y : y - (size - radius)
  return cx * cx + cy * cy <= radius * radius
}

/** 两条白色横杠的位置按尺寸等比缩放。 */
function barRows(size) {
  const barHeight = Math.max(1, Math.round(size * 0.09))
  const gap = Math.max(1, Math.round(size * 0.13))
  const centerY = Math.round(size / 2)
  const topStart = centerY - barHeight - Math.round(gap / 2)
  const bottomStart = centerY + Math.round(gap / 2)
  return { barHeight, topStart, bottomStart }
}

function buildPixels(size) {
  const pixels = Buffer.alloc(size * size * 4, 0)
  const radius = radiusFor(size)
  const { barHeight, topStart, bottomStart } = barRows(size)
  const left = Math.round(size * 0.25)
  const rightLong = Math.round(size * 0.75)
  const rightShort = Math.round(size * 0.62)

  for (let y = 0; y < size; y += 1) {
    for (let x = 0; x < size; x += 1) {
      const offset = (y * size + x) * 4
      if (!inRoundedRect(x, y, size, radius)) {
        continue
      }
      const inTopBar =
        y >= topStart && y < topStart + barHeight && x >= left && x < rightLong
      const inBottomBar =
        y >= bottomStart && y < bottomStart + barHeight && x >= left && x < rightShort
      const color = inTopBar || inBottomBar ? FG : BG
      pixels[offset] = color[0]
      pixels[offset + 1] = color[1]
      pixels[offset + 2] = color[2]
      pixels[offset + 3] = color[3]
    }
  }
  return pixels
}

function buildRawData(size, pixels) {
  const stride = size * 4
  const raw = Buffer.alloc((stride + 1) * size)
  for (let y = 0; y < size; y += 1) {
    raw[y * (stride + 1)] = 0
    pixels.copy(raw, y * (stride + 1) + 1, y * stride, (y + 1) * stride)
  }
  return raw
}

const CRC_TABLE = (() => {
  const table = new Int32Array(256)
  for (let n = 0; n < 256; n += 1) {
    let c = n
    for (let k = 0; k < 8; k += 1) {
      c = c & 1 ? 0xedb88320 ^ (c >>> 1) : c >>> 1
    }
    table[n] = c
  }
  return table
})()

function crc32(buffer) {
  let crc = -1
  for (const byte of buffer) {
    crc = CRC_TABLE[(crc ^ byte) & 0xff] ^ (crc >>> 8)
  }
  return (crc ^ -1) >>> 0
}

function chunk(type, data) {
  const length = Buffer.alloc(4)
  length.writeUInt32BE(data.length, 0)
  const typeBuffer = Buffer.from(type, 'ascii')
  const crcBuffer = Buffer.alloc(4)
  crcBuffer.writeUInt32BE(crc32(Buffer.concat([typeBuffer, data])), 0)
  return Buffer.concat([length, typeBuffer, data, crcBuffer])
}

function buildPng(size) {
  const signature = Buffer.from([0x89, 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a])
  const ihdr = Buffer.alloc(13)
  ihdr.writeUInt32BE(size, 0)
  ihdr.writeUInt32BE(size, 4)
  ihdr[8] = 8
  ihdr[9] = 6
  ihdr[10] = 0
  ihdr[11] = 0
  ihdr[12] = 0
  const idat = deflateSync(buildRawData(size, buildPixels(size)), { level: 9 })
  return Buffer.concat([
    signature,
    chunk('IHDR', ihdr),
    chunk('IDAT', idat),
    chunk('IEND', Buffer.alloc(0)),
  ])
}

/**
 * 构造 ICO：ICONDIR + ICONDIRENTRY[] + PNG 数据（Windows Vista+ 支持 PNG 压缩条目）。
 */
function buildIco(sizes) {
  const images = sizes.map((size) => ({ size, png: buildPng(size) }))
  const header = Buffer.alloc(6)
  header.writeUInt16LE(0, 0) // reserved
  header.writeUInt16LE(1, 2) // type = icon
  header.writeUInt16LE(images.length, 4)

  const entries = Buffer.alloc(16 * images.length)
  let offset = 6 + entries.length
  images.forEach((image, index) => {
    const base = index * 16
    entries[base] = image.size >= 256 ? 0 : image.size // 0 表示 256
    entries[base + 1] = image.size >= 256 ? 0 : image.size
    entries[base + 2] = 0 // palette
    entries[base + 3] = 0 // reserved
    entries.writeUInt16LE(1, base + 4) // color planes
    entries.writeUInt16LE(32, base + 6) // bits per pixel
    entries.writeUInt32BE(0, base + 8)
    entries.writeUInt32LE(image.png.length, base + 8)
    entries.writeUInt32LE(offset, base + 12)
    offset += image.png.length
  })

  return Buffer.concat([header, entries, ...images.map((image) => image.png)])
}

mkdirSync(RESOURCES, { recursive: true })

const iconPng = buildPng(256)
writeFileSync(join(RESOURCES, 'icon.png'), iconPng)

const trayPng = buildPng(32)
writeFileSync(join(RESOURCES, 'tray.png'), trayPng)

const ico = buildIco([16, 32, 48, 64, 128, 256])
writeFileSync(join(RESOURCES, 'icon.ico'), ico)

process.stdout.write(
  [
    `icon.png  ${iconPng.length} bytes`,
    `tray.png  ${trayPng.length} bytes`,
    `icon.ico  ${ico.length} bytes (6 sizes)`,
  ].join('\n') + '\n',
)
