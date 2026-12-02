import { randomBytes } from 'node:crypto'

/** 令牌长度：32 字节 → 64 个十六进制字符（基线 §9.3）。 */
export const TOKEN_BYTES = 32
export const TOKEN_HEX_LENGTH = TOKEN_BYTES * 2

/**
 * 生成每次启动都不同的本地访问令牌。
 *
 * 令牌只存在于主进程内存与 Java 子进程环境变量中，**不落盘、不写日志**。
 */
export function generateLocalToken(): string {
  return randomBytes(TOKEN_BYTES).toString('hex')
}

/** 校验令牌格式（64 位小写十六进制）。 */
export function isValidTokenFormat(token: string | undefined | null): boolean {
  return typeof token === 'string' && new RegExp(`^[0-9a-f]{${TOKEN_HEX_LENGTH}}$`).test(token)
}
