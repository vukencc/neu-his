// Codex 辅助提取工作台启动检查，使用模拟科室响应。
import { createApp } from 'vue'
import { expect, it, vi } from 'vitest'
import { createMemoryHistory } from 'vue-router'
import App from '../src/App.vue'
import { createWorkspaceRouter } from '../src/router'

vi.mock('axios', () => ({ default: { get: vi.fn().mockResolvedValue({ data: [] }) } }))

it('工作台能启动、切换到门诊医生并展开病历首页', async () => {
  const root = document.createElement('div')
  const router = createWorkspaceRouter(createMemoryHistory())
  await router.push('/')
  const app = createApp(App).use(router)
  app.mount(root)
  try {
    expect(root.querySelector('h1')?.textContent).toContain('挂号收费员')
    root.querySelector<HTMLAnchorElement>('a[href="/physician"]')?.click()
    await vi.waitFor(() => expect(root.querySelector('h1')?.textContent).toContain('门诊医生'))
    const record = root.querySelector<HTMLAnchorElement>('a[href="/physician/07"]')
    expect(record?.textContent).toContain('病历首页')
    record?.click()
    await vi.waitFor(() => expect(record?.getAttribute('aria-expanded')).toBe('true'))
  } finally {
    app.unmount()
  }
})
