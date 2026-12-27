// Codex 生成初稿。启用 Vue、TypeScript 和 ESLint 基础检查。
import js from '@eslint/js'
import vue from 'eslint-plugin-vue'
import ts from 'typescript-eslint'

export default [
  { ignores: ['dist/**', 'coverage/**'] },
  js.configs.recommended,
  ...ts.configs.recommended,
  ...vue.configs['flat/essential'],
  {
    files: ['**/*.vue'],
    rules: { 'max-lines': ['error', 500] },
    languageOptions: {
      parserOptions: { parser: ts.parser },
    },
  },
]
