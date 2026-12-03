import type { Config } from 'tailwindcss'

/**
 * Tailwind CSS 3.4 配置（ADR-003：不升级 v4）。
 *
 * `preflight: false`：避免 Tailwind 的 reset 覆盖 Element Plus 组件样式；
 * 基础重置在 `src/styles/tailwind.css` 中自行维护。
 */
export default {
  // darkMode: 'class' —— 由 useTheme 在 <html> 上切换 .dark（TASK-048）
  darkMode: 'class',
  content: ['./src/**/*.{vue,ts,html}'],
  preflight: false,
  theme: {
    extend: {
      colors: {
        // 与 element-theme.css 的 CSS 变量保持一致
        surface: 'var(--icp-surface)',
        'surface-raised': 'var(--icp-surface-raised)',
        border: 'var(--icp-border)',
        content: 'var(--icp-text)',
        'content-muted': 'var(--icp-text-muted)',
        primary: 'var(--icp-primary)',
        danger: 'var(--icp-danger)',
      },
      borderRadius: {
        card: '8px',
      },
    },
  },
  plugins: [],
} satisfies Config
