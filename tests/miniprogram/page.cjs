// Codex 辅助编写。运行原生 Page 的事件处理函数，仅替换微信平台接口，不模拟业务逻辑。
const assert = require('node:assert/strict')
const { setImmediate: nextTick } = require('node:timers/promises')

const prefix = '/api/v1/triage/'

function mount(transport) {
  const tasks = []
  const calls = []
  const device = { confirm: true, allowCopy: true, clipboard: '', writes: 0 }
  global.wx = {
    getAccountInfoSync: () => ({ miniProgram: { envVersion: 'develop' } }),
    request(options) {
      const { url, method, header, data, success, fail, complete } = options
      const target = new URL(url)
      const request = { path: target.pathname.slice(prefix.length), method, header, data }
      calls.push(request)
      tasks.push(async () => {
        assert.ok(target.pathname.startsWith(prefix) && !target.search, '请求应使用导诊路径且不含查询参数')
        const response = await transport(request)
        if (response === null) fail({ errMsg: 'request:fail timeout' })
        else success(structuredClone(response))
        complete?.()
      })
      // 即使取消，请求仍可能已发出。刻意放行迟到回调，检验页面生命周期保护。
      return { abort() { request.aborted = true } }
    },
    showModal({ success }) {
      queueMicrotask(() => success?.({ confirm: device.confirm, cancel: !device.confirm }))
    },
    setClipboardData({ data, success, fail, complete }) {
      queueMicrotask(() => {
        if (device.allowCopy) {
          device.clipboard = data
          success?.()
        } else fail?.({ errMsg: 'setClipboardData:fail' })
        complete?.()
      })
    },
    showToast() {},
    pageScrollTo() {},
    nextTick: queueMicrotask,
  }

  let page
  global.Page = definition => {
    page = {
      ...definition,
      data: structuredClone(definition.data),
      setData(patch, callback) {
        device.writes++
        Object.assign(this.data, structuredClone(patch))
        if (callback) queueMicrotask(() => callback.call(this))
      },
    }
  }
  const entry = require.resolve('../../miniprogram/pages/triage/index.js')
  delete require.cache[entry]
  require(entry)
  delete global.Page

  // 等待微信异步回调、页面 Promise 和 409 后的补查等连锁请求。
  async function settle() {
    await nextTick()
    while (tasks.length) {
      await Promise.all(tasks.splice(0).map(task => task()))
      await nextTick()
    }
  }
  function tap(name, dataset = {}) {
    return page[name]({ currentTarget: { dataset } })
  }
  async function act(name, dataset) {
    const result = tap(name, dataset)
    await settle()
    await result
  }
  function input(value) {
    page.onInput({ detail: { value } })
  }
  return { page, data: page.data, calls, device, tap, act, input, settle }
}

module.exports = { mount, prefix }
