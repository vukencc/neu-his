// Codex 生成初稿。检查岗位清单，使用模拟 HTTP 响应检验科室查询。
import { createApp, type App as VueApp } from 'vue'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import axios from 'axios'
import { workspaces } from '../src/catalog'
import DepartmentDirectory from '../src/components/DepartmentDirectory.vue'

vi.mock('axios', () => ({ default: { get: vi.fn() } }))
const http = vi.mocked(axios.get)
let app: VueApp
let root: HTMLDivElement

function get(selector: string) {
  const node = root.querySelector<HTMLElement>(selector)
  if (!node) throw new Error('Missing element ' + selector)
  return node
}

// Allow pending requests and Vue's DOM updates to settle.
const flush = () => new Promise<void>((resolve) => setImmediate(resolve))

beforeEach(() => {
  root = document.createElement('div')
  document.body.append(root)
  app = createApp(DepartmentDirectory)
  http.mockResolvedValue({ data: [] })
})

afterEach(() => {
  if (root.hasChildNodes()) app.unmount()
  root.remove()
  http.mockReset()
})

describe('岗位工作台', () => {
  it('覆盖六个岗位和编号连续的 32 项功能，保留 13 项主线标记', () => {
    expect(workspaces.map((w) => w.features.length)).toEqual([5, 11, 4, 4, 4, 4])
    const features = workspaces.flatMap((w) => w.features)
    expect(features.map((f) => f.id)).toEqual(
      Array.from({ length: 32 }, (_, i) => String(i + 1).padStart(2, '0')),
    )
    expect(features.filter((f) => f.primary)).toHaveLength(13)
  })
})

describe('科室目录', () => {
  async function search(query: string) {
    const input = get('input') as HTMLInputElement
    input.value = query
    input.dispatchEvent(new Event('input', { bubbles: true }))
    await flush()
  }

  it('从后端获取科室并在本地过滤，清空查询时恢复列表', async () => {
    http.mockResolvedValueOnce({ data: [{ id: 8, name: '内科' }, { id: 11, name: '外科' }] })
    app.mount(root)
    expect(root.textContent).toContain('正在加载')
    await flush()
    expect(http).toHaveBeenCalledWith('/api/v1/departments', expect.objectContaining({
      timeout: 8000, signal: expect.any(AbortSignal),
    }))
    expect(root.querySelectorAll('li')).toHaveLength(2)
    await search('内')
    expect(get('li').textContent?.trim()).toBe('内科')
    expect(root.textContent).not.toContain('外科')
    await search('待查询')
    expect(root.textContent).toContain('未找到匹配的科室')
    await search('')
    expect(root.querySelectorAll('li')).toHaveLength(2)
  })

  it('空目录不呈现伪造数据，刷新后能显示新科室', async () => {
    app.mount(root)
    await flush()
    expect(root.textContent).toContain('暂无科室记录')
    http.mockResolvedValueOnce({ data: [{ id: 9, name: '眼科' }] })
    get('button[aria-label="刷新科室目录"]').click()
    await flush()
    expect(get('li').textContent?.trim()).toBe('眼科')
  })

  it('网络错误时隐藏原始异常，支持重试', async () => {
    http.mockRejectedValueOnce(new Error('internal details'))
    app.mount(root)
    await flush()
    expect(get('[role="alert"]').textContent).toContain('科室目录加载失败')
    expect(root.textContent).not.toContain('internal details')
    get('button').click()
    await flush()
    expect(root.textContent).toContain('暂无科室记录')
  })

  it.each([
    { data: null },
    { data: 'html' },
    { data: [{ id: 'bad', name: '无效' }] },
    { data: [{ id: 1, name: '' }] },
  ])('拒绝不符合接口约定的数据 $data', async (response) => {
    http.mockResolvedValueOnce(response)
    app.mount(root)
    await flush()
    expect(get('[role="alert"]').textContent).toContain('科室目录加载失败')
  })
})
