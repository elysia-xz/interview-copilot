// PostCSS 配置（Tailwind CSS 3.4 + Autoprefixer）
// 由 electron.vite.config.ts 显式指向本文件（renderer root 为 src/）。
module.exports = {
  plugins: {
    tailwindcss: { config: './tailwind.config.ts' },
    autoprefixer: {},
  },
}
