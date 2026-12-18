// Codex 辅助编写。启动入口直接使用导诊会话，不依赖浏览器缓存。
import { createApp } from 'vue'
import { expect, it, vi } from 'vitest'
import axios from 'axios'
import App from '../src/App.vue'

it('打开即进入问询，展示本次服务器问题、模拟输入提示和快捷示例', async () => {
  const request = vi.spyOn(axios, 'request').mockResolvedValueOnce({
    data: {
      token: crypto.randomUUID(),
      state: {
        revision: 0, phase: 'ASKING', question: '请说说主要症状。', symptom: '', duration: '', extra: '',
        recommended: null, department: null, departments: [], slots: [], selected: null, confirmationId: null, receipt: null,
      },
    },
  })
  const root = document.createElement('div')
  const app = createApp(App)
  app.mount(root)
  try {
    await vi.waitFor(() => expect(root.querySelector('textarea')?.maxLength).toBe(200))
    expect(request).toHaveBeenCalledExactlyOnceWith(expect.objectContaining({
      url: '/api/v1/triage/sessions', method: 'post', data: {},
    }))
    expect(request.mock.calls[0][0].headers).not.toHaveProperty('Authorization')
    expect(root.querySelector('main')?.textContent).toContain('请说说主要症状。')
    expect(root.querySelector('footer')?.textContent).toContain('仅供教学模拟')
    expect(root.querySelector('.examples')?.textContent).toContain('咳嗽')
    expect(root.querySelectorAll('.steps li')).toHaveLength(4)
    expect(root.querySelector('[aria-current]')?.textContent).toContain('描述症状')
  } finally {
    app.unmount()
  }
})
