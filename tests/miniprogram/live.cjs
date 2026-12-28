// Codex 辅助编写。仅用于独立教学库，实际提交两笔模拟挂号。微信 API 由 Node 桥接，后端使用真实 HTTP。
const assert = require('node:assert/strict')
const { mount, prefix } = require('./page.cjs')

const port = Number(process.env.SERVER_PORT)
if (!Number.isInteger(port) || port < 1 || port > 65535 || port === 8080) {
  throw new Error('请用 SERVER_PORT 显式指定连接隔离测试库的本机后端端口，禁止使用日常端口 8080。')
}
const base = 'http://127.0.0.1:' + port + prefix

async function run() {
  let state, token, droppedReceipt, previousSlot
  const app = mount(async ({ path, method, header, data }) => {
    const expected = path === 'state' ? 'GET' : path === 'sessions/current' ? 'DELETE' : 'POST'
    assert.equal(method, expected)
    assert.ok(path === 'sessions' ? !header.Authorization : header.Authorization === 'Bearer ' + token)
    if (path !== 'sessions' && method === 'POST') assert.ok(data.revision === state.revision)
    if (path === 'confirm') {
      assert.ok(state.phase === 'PENDING' && data.confirmed && data.confirmationId === state.confirmationId)
      assert.deepEqual(Object.keys(data).sort(), ['confirmationId', 'confirmed', 'revision'])
    }
    const response = await fetch(base + path, {
      method, headers: header, body: method === 'POST' ? JSON.stringify(data) : undefined,
      signal: AbortSignal.timeout(25000), redirect: 'error',
    })
    console.log(method, path, response.status)
    assert.equal(response.status, method === 'DELETE' ? 204 : 200)
    const result = response.status === 204 ? null : await response.json()
    if (path === 'sessions') {
      assert.ok(result.token && result.token !== token)
      token = result.token
      state = result.state
    } else state = result
    // 真实调用已经完成，刻意只丢弃第一次确认的成功响应。
    if (path === 'confirm' && !droppedReceipt) {
      assert.ok(state.phase === 'BOOKED' && state.receipt?.number)
      droppedReceipt = state.receipt
      return null
    }
    return { statusCode: response.status, data: result }
  })

  const { act, tap, input, settle, data, calls, device } = app
  async function restart() {
    const old = token
    await act('restart')
    assert.ok(data.phase === 'ASKING' && !data.hasInfo && !data.receiptNumber && !data.details)
    const res = await fetch(base + 'state', {
      headers: { Authorization: 'Bearer ' + old }, signal: AbortSignal.timeout(5000), redirect: 'error',
    })
    assert.equal(res.status, 401)
    console.log('旧会话 GET state 401，新会话已清空问询和预约信息')
  }

  await act('onLoad')
  assert.equal(data.phase, 'ASKING')
  for (const multi of [true, false]) {
    if (multi) {
      for (const text of ['咳嗽', '3天', '没有']) await act('quick', { text })
    } else {
      input('皮疹两天，无其他不适')
      await act('send')
    }
    assert.equal(data.step, 2)
    assert.equal(data.recommended.name, multi ? '内科' : '皮肤科')
    assert.ok(data.summary.length === 3 && data.summary.every(row => row.value))
    await act('chooseDepartment', { id: data.recommended.id })
    assert.equal(data.step, 3)
    if (multi) {
      await act('chooseSlot', { id: data.slots[0].id })
      assert.ok(data.canConfirm)
      await act('back')
      await act('back')
      assert.ok(data.recommended.chosen && !data.canConfirm)
      const skin = data.alternatives.find(row => row.name === '皮肤科')
      await act('chooseDepartment', { id: skin.id })
      assert.ok(!state.selected && !state.confirmationId && state.department.id === skin.id)
      await act('refresh')
    } else {
      const remaining = state.slots.find(row => row.id === previousSlot.id)?.remaining ?? 0
      assert.equal(remaining, previousSlot.remaining - 1)
      console.log('首次挂号余号', previousSlot.remaining, '→', remaining)
    }
    for (const period of ['上午', '下午', '全部']) {
      await act('choosePeriod', { period })
      for (const { date } of data.dates) {
        await act('chooseDate', { date })
        const rows = state.slots.filter(row => row.date === date && (period === '全部' || row.period.includes(period)))
        assert.deepEqual(data.slots.map(row => row.id), rows.map(row => row.id))
      }
    }
    const slot = state.slots.find(row => row.id === data.slots[0].id)
    assert.ok(slot && data.slots[0].price === slot.fee.toFixed(2))
    previousSlot = slot
    await act('chooseSlot', { id: slot.id })
    assert.ok(data.canConfirm && data.step === 4 && !data.receiptNumber)
    const fields = [state.department.name, slot.doctorName, slot.date, slot.period, slot.fee.toFixed(2)]
    const details = () => {
      const t = data.details
      return [t.departmentName, t.doctorName, t.date, t.period, t.price]
    }
    assert.deepEqual(details(), fields)
    tap('confirm')
    tap('confirm')
    await settle()
    if (multi) {
      assert.ok(data.needsSync && !data.receiptNumber && !data.canConfirm)
      await act('sync')
      assert.deepEqual(state.receipt, droppedReceipt)
    }
    assert.equal(data.phase, 'BOOKED')
    assert.deepEqual(details(), fields)
    assert.ok(state.receipt.slotId === slot.id && data.receiptNumber === state.receipt.number)
    const r = state.receipt
    assert.deepEqual([r.departmentName, r.doctorName, r.date, r.period, r.fee.toFixed(2)], fields)
    assert.ok(!JSON.stringify(data).includes(token))
    await act('copy', { kind: 'receipt' })
    for (const text of [...fields, r.number]) assert.ok(device.clipboard.includes(text))
    assert.ok(!device.clipboard.includes(token) && !device.clipboard.includes(state.symptom))
    device.allowCopy = false
    await act('copy', { kind: 'receipt' })
    assert.equal(data.manualCopy, device.clipboard)
    device.allowCopy = true
    console.log('模拟回执核对通过，班次', slot.id, '，科室、医生、日期、时段、金额及编号一致')
    await restart()
  }

  input('突发胸痛')
  await act('send')
  assert.ok(data.phase === 'URGENT' && !data.canConfirm)
  await act('confirm')
  assert.equal(calls.filter(c => c.path === 'confirm').length, 2)
  assert.equal(calls.filter(c => c.path === 'state').length, 1)
  await act('onUnload')
  console.log('通过多轮、整句与紧急三条流程，2 次确认，1 次丢失响应后核验')
}

run().catch(error => {
  // 仅显示失败位置，禁止输出包含会话和请求体的对象。
  console.error('小程序联调未通过', error.name, error.stack?.split('\n').find(line => line.includes('live.cjs:')))
  process.exitCode = 1
})
