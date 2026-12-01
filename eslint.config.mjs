// ESLint 9 flat config —— Interview Copilot
// 依赖在 TASK-003 通过根 package.json 安装（eslint 9.39.5 / typescript-eslint 8.74.0 /
// eslint-plugin-vue 10.12.1 / vue-eslint-parser 10.4.2 / globals 17.14.0）。
// 本文件只负责规则与忽略范围，不依赖任何本地编译模块。
import globals from 'globals'
import tseslint from 'typescript-eslint'
import pluginVue from 'eslint-plugin-vue'
import vueParser from 'vue-eslint-parser'

export default tseslint.config(
  // ---- 忽略范围 ----
  {
    ignores: [
      '**/node_modules/**',
      '**/dist/**',
      '**/out/**',
      '**/build/**',
      '**/target/**',
      '**/coverage/**',
      '**/test-results/**',
      '**/playwright-report/**',
      '**/.git/**',
      // 构建产物与生成文件
      '**/*.min.js',
      '**/apps/server/**',
    ],
  },

  // ---- TypeScript（recommended 已含 ESLint 基础推荐规则）----
  ...tseslint.configs.recommended,

  // ---- Vue 3 ----
  ...pluginVue.configs['flat/recommended'],

  // ---- 通用语言选项 ----
  {
    languageOptions: {
      ecmaVersion: 2022,
      sourceType: 'module',
      globals: {
        ...globals.browser,
        ...globals.node,
        ...globals.es2022,
      },
    },
  },

  // ---- Vue 文件：用 vue-eslint-parser + TS parser 解析 <script lang="ts"> ----
  {
    files: ['**/*.vue'],
    languageOptions: {
      parser: vueParser,
      parserOptions: {
        parser: tseslint.parser,
        ecmaVersion: 2022,
        sourceType: 'module',
        extraFileExtensions: ['.vue'],
      },
    },
  },

  // ---- 项目规则（与 DEVELOPMENT.md §10 对齐）----
  {
    files: ['**/*.{ts,tsx,js,mjs,cjs,vue}'],
    rules: {
      // 正确性
      'no-console': ['warn', { allow: ['warn', 'error'] }],
      'no-debugger': 'error',
      eqeqeq: ['error', 'always', { null: 'ignore' }],
      'no-var': 'error',
      'prefer-const': 'error',

      // TypeScript
      '@typescript-eslint/no-unused-vars': [
        'warn',
        { argsIgnorePattern: '^_', varsIgnorePattern: '^_' },
      ],
      '@typescript-eslint/no-explicit-any': 'warn',
      '@typescript-eslint/consistent-type-imports': 'off',

      // Vue
      'vue/multi-word-component-names': 'off',
      'vue/require-default-prop': 'off',
      'vue/max-attributes-per-line': 'off',
      'vue/singleline-html-element-content-newline': 'off',
      'vue/html-self-closing': 'off',
    },
  },

  // ---- 测试文件放宽 ----
  {
    files: ['**/*.{test,spec}.{ts,js}', '**/tests/**', '**/e2e/**'],
    rules: {
      'no-console': 'off',
      '@typescript-eslint/no-explicit-any': 'off',
    },
  }
)
