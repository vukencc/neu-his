// @vitest-environment node
// Codex 辅助编写。只强制执行 Vue 文件行数上限，其他 lint 规则保持原有检查方式。
import { ESLint } from 'eslint'
import { expect, it } from 'vitest'

const eslint = new ESLint({
  allowInlineConfig: false,
  ruleFilter: ({ ruleId }) => ruleId === 'max-lines',
})

it('每个 Vue 单文件组件最多 500 行', async () => {
  const results = await eslint.lintFiles('**/*.vue')
  for (const result of results) {
    expect(result.messages, result.filePath).toEqual([])
  }
})

it('模板、脚本、样式、空行和注释全部计入，恰好 500 行通过，第 501 行报错', async () => {
  const options = { filePath: 'src/LineLimitExample.vue' }
  const source = '<template><div /></template>\n<script setup></script>\n<style>\n'
    + '\n/* 示例 */\n'.repeat(248) + '</style>\n'
  const [atLimit] = await eslint.lintText(source, options)
  const [overLimit] = await eslint.lintText(source + '\n', options)
  expect(atLimit.messages).toEqual([])
  expect(overLimit.messages).toMatchObject([{ ruleId: 'max-lines', line: 501 }])
})
