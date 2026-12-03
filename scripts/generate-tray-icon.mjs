/**
 * 生成托盘占位图标（TASK-047）。
 *
 * 为什么用脚本生成而不是随手放一张图：
 * - 仓库里没有设计资源，占位图标需要**可复现、可审查**（纯代码生成，无二进制黑盒）；
 * - 不引入任何图像处理依赖（只用 Node 内置 zlib + 手写 PNG 容器）；
 * - TASK-052 定稿真实图标后，删除本脚本与产物即可。
 *
 * 用法：node scripts/generate-tray-icon.mjs
 * 产物：apps/desktop/resources/tray.png（32×32 RGBA）
 */

import { deflateSync } from 'node:zlib'
import { writeFileSync, mkdirSync } from 'node:fs'
import { dirname, join, resolve } from 'node:path'
import { fileURLToPath } from 'node:url'

const __dirname = dirname(fileURLToPath(import.meta.url))
const ROOT = resolve(__dirname, '..')
const SIZE = 32

/** 背景色（与产品主色接近的蓝）与前景色（白）。 */
const BG = [43, 108, 245, 255]
const FG = [255, 255, 255, 255]

/** 圆角半径（像素）。 */
const RADIUS = 7

function inRoundedRect(x, y, width, height, radius) {
  const insideX = x >= radius && x < width - radius
  const insideY = y >= radius && y < height - radius
  if (insideX || insideY) {
    return true
  }
  const cx = x < radius ? radius - 1 - x : x - (width - radius)
  const cy = y < radius ? radius - 1 - y : y - (height - radius)
  return cx * cx + cy * cy <= radius * radius
}

/** 构造 RGBA 像素缓冲：圆角蓝底 + 两条白色横杠（像文本行，16px 下仍可辨识）。 */
function buildPixels() {
  const pixels = Buffer.alloc(SIZE * SIZE * 4, 0)
  for (let y = 0; y < SIZE; y += 1) {
    for (let x = 0; x < SIZE; x += 1) {
      const offset = (y * SIZE + x) * 4
      if (!inRoundedRect(x, y, SIZE, SIZE, RADIUS)) {
        continue
      }
      const isBar1 = y >= 11 && y <= 13 && x >= 8 && x <= 23
      const isBar2 = y >= 18 && y <= 20 && x >= 8 && x <= 19
      const color = isBar1 || isBar2 ? FG : BG
      pixels[offset] = color[0]
      pixels[offset + 1] = color[1]
      pixels[offset + 2] = color[2]
      pixels[offset + 3] = color[3]
    }
  }
  return pixels
}

/** PNG 每个扫描行前置一个 filter 字节（0 = None）。 */
function buildRawData(pixels) {
  const stride = SIZE * 4
  const raw = Buffer.alloc((stride + 1) * SIZE)
  for (let y = 0; y < SIZE; y += 1) {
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

function buildPng() {
  const signature = Buffer.from([0x89, 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a])

  const ihdr = Buffer.alloc(13)
  ihdr.writeUInt32BE(SIZE, 0)
  ihdr.writeUInt32BE(SIZE, 4)
  ihdr[8] = 8 // bit depth
  ihdr[9] = 6 // color type: RGBA
  ihdr[10] = 0 // compression
  ihdr[11] = 0 // filter
  ihdr[12] = 0 // interlace

  const idat = deflateSync(buildRawData(buildPixels()), { level: 9 })

  return Buffer.concat([
    signature,
    chunk('IHDR', ihdr),
    chunk('IDAT', idat),
    chunk('IEND', Buffer.alloc(0)),
  ])
}

const target = join(ROOT, 'apps', 'desktop', 'resources', 'tray.png')
mkdirSync(dirname(target), { recursive: true })
writeFileSync(target, buildPng())
console.log(`tray icon written: ${target}`)
