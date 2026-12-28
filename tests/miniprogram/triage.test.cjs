// Codex 辅助编写。只使用虚构的问询、排班和接口响应。
const { test } = require('node:test')
const assert = require('node:assert/strict')
const { randomBytes, randomUUID } = require('node:crypto')
const { readFileSync } = require('node:fs')
const { join } = require('node:path')
const { mount } = require('./page.cjs')

const internal = { id: 1, name: '内科' }
const skin = { id: 3, name: '皮肤科' }
const first = {
  id: 10, departmentId: 1, doctorName: '模拟甲', title: '主治医师', specialty: '呼吸与咳嗽',
  date: '2030-05-12', period: '上午 08:00–10:00', fee: 12, remaining: 4,
}
const second = { ...first, id: 8, doctorName: '模拟乙', remaining: 1 }
const later = { ...first, id: 19, date: '2030-05-13', period: '下午 14:00–16:00' }
const initial = {
  phase: 'ASKING', revision: 0, question: '主要不适是什么？', symptom: '', duration: '', extra: '',
  departments: [], slots: [], recommended: null, department: null, selected: null,
  receipt: null, confirmationId: null,
}
const session = () => ({ token: randomBytes(32).toString('base64url'), state: initial })
const fresh = session()
const asking = { ...initial, revision: 1, symptom: '咳嗽', question: '持续多久？' }
const extra = { ...asking, revision: 2, duration: '3天', question: '有其他不适吗？' }
const recommended = {
  ...extra, revision: 3, extra: '没有', phase: 'RECOMMENDED', recommended: internal,
  departments: [internal, skin], question: '请选科室。',
}
const choosing = {
  ...recommended, revision: 4, phase: 'CHOOSING', department: internal, question: '请选择班次。',
  slots: [first, later, second],
}
const pending = {
  ...choosing, revision: 5, phase: 'PENDING', selected: first, confirmationId: randomUUID(),
}
const receipt = {
  slotId: 10, number: 'GH-TEST-001', departmentName: '内科', doctorName: first.doctorName,
  date: first.date, period: first.period, fee: 12,
}
const booked = { ...pending, revision: 6, phase: 'BOOKED', receipt }

function mock(...replies) {
  const app = mount(() => {
    assert.ok(replies.length, '不应发出多余请求')
    const next = replies.shift()
    return next === null || next.statusCode ? next : { statusCode: 200, data: next }
  })
  return app
}
async function toDoctors(schedule, ...replies) {
  const app = mock(fresh, asking, extra, recommended, schedule, ...replies)
  await app.act('onLoad')
  for (const text of ['咳嗽', '3天', '没有']) await app.act('quick', { text })
  await app.act('chooseDepartment', { id: 1 })
  return app
}
async function toReview(...replies) {
  const app = await toDoctors(choosing, pending, ...replies)
  await app.act('chooseSlot', { id: 10 })
  return app
}

test('体验版和正式版拒绝开发环境的本机 HTTP 接口', () => {
  const { checkOrigin } = require('../../miniprogram/lib/api.js')
  const local = 'http://127.0.0.1:8080'
  assert.doesNotThrow(() => checkOrigin(local, 'develop'))
  for (const version of ['trial', 'release']) {
    assert.throws(() => checkOrigin(local, version))
    assert.doesNotThrow(() => checkOrigin('https://triage.example.org', version))
  }
})

test('原生模板的交互事件均指向页面处理函数，确认和核对入口独立', () => {
  const { page } = mock()
  const template = readFileSync(join(__dirname, '../../miniprogram/pages/triage/index.wxml'), 'utf8')
  const handlers = new Set(Array.from(template.matchAll(/\b(?:bind|catch):?(?:tap|input|confirm)="([^"]+)"/g), m => m[1]))
  for (const name of handlers) assert.equal(typeof page[name], 'function', name)
  for (const name of ['send', 'chooseDepartment', 'chooseSlot', 'confirm', 'sync']) assert.ok(handlers.has(name))
})

test('首次连接服务不可用可手动重连，无需重复打开页面', async () => {
  const app = mock({ statusCode: 503, data: { code: 'MODEL_UNAVAILABLE' } }, fresh)
  await app.act('onLoad')
  assert.ok(!app.data.phase && app.data.error && !app.data.locked)
  await app.act('connect')
  assert.equal(app.data.phase, 'ASKING')
  assert.ok(!app.data.error)
})

test('逐轮问询、明确确认与回执复制，连点只提交一次', async () => {
  const app = await toReview(booked)
  const { data, calls, device } = app
  assert.equal(data.step, 4)
  assert.equal(data.details.doctorName, first.doctorName)
  assert.equal(data.details.price, '12.00')
  assert.ok(data.canConfirm)
  assert.ok(!JSON.stringify(data).includes(pending.confirmationId))
  assert.equal(calls.length, 6)
  app.tap('confirm')
  app.tap('confirm')
  assert.ok(data.locked && !data.canConfirm)
  await app.settle()
  assert.deepEqual(calls.map(c => c.path), [
    'sessions', 'messages', 'messages', 'messages', 'departments/select', 'slots/select', 'confirm',
  ])
  assert.ok(calls.every(c => c.method === 'POST'))
  assert.ok(!calls[0].header?.Authorization)
  assert.ok(calls.slice(1).every(c => c.header.Authorization === 'Bearer ' + fresh.token))
  assert.deepEqual(calls.slice(1).map(c => c.data), [
    { revision: 0, text: '咳嗽' }, { revision: 1, text: '3天' }, { revision: 2, text: '没有' },
    { revision: 3, departmentId: 1 }, { revision: 4, slotId: 10 },
    { revision: 5, confirmed: true, confirmationId: pending.confirmationId },
  ])
  assert.equal(data.receiptNumber, receipt.number)
  await app.act('copy', { kind: 'number' })
  assert.equal(device.clipboard, receipt.number)
  await app.act('copy', { kind: 'receipt' })
  for (const item of [receipt.number, first.doctorName, '内科', first.date, first.period, '12.00']) {
    assert.ok(device.clipboard.includes(item))
  }
  for (const item of ['咳嗽', fresh.token, pending.confirmationId]) assert.ok(!device.clipboard.includes(item))
  device.allowCopy = false
  await app.act('copy', { kind: 'receipt' })
  assert.equal(data.manualCopy, device.clipboard)
  assert.ok(!JSON.stringify(data).includes(fresh.token))
})

test('空白、超长和敏感信息不离开页面，整句回答一轮即可完成摘要', async () => {
  const app = mock(fresh, { ...recommended, revision: 1 })
  await app.act('onLoad')
  for (const text of ['  ', '咳'.repeat(201), '我的电话是０００００００００００']) {
    app.input(text)
    await app.act('send')
    assert.equal(app.calls.length, 1)
  }
  app.input('咳嗽3天，没有其他不适')
  await app.act('send')
  assert.equal(app.data.step, 2)
  assert.equal(app.calls.length, 2)
  assert.deepEqual(app.data.summary.map(row => row.value), ['咳嗽', '3天', '没有'])
  assert.equal(app.data.recommended.id, 1)
  assert.deepEqual(app.data.alternatives.map(row => row.id), [3])
})

test('快捷回复失败后重试原选项，不误送输入框中其他草稿', async () => {
  const app = mock(fresh, null, asking)
  await app.act('onLoad')
  await app.act('swap')
  assert.ok(app.data.options.includes('皮疹'))
  await app.act('swap')
  app.input('皮疹')
  await app.act('quick', { text: '咳嗽' })
  assert.ok(app.data.retry && app.data.error)
  await app.act('retrySend')
  assert.deepEqual(app.calls.slice(1).map(c => c.data), Array(2).fill({ revision: 0, text: '咳嗽' }))
  assert.equal(app.data.answered, 1)
  assert.equal(app.data.history.length, 1)
  assert.ok(!app.data.retry && app.data.options.includes('3天'))
})

test('失效推荐不进入可选科室，手动选择目录内科室后继续', async () => {
  const invalid = { ...recommended, recommended: { id: 99, name: '停用科室' }, revision: 1 }
  const app = mock(fresh, invalid, { ...choosing, revision: 2 })
  await app.act('onLoad')
  app.input('咳嗽3天，没有其他不适')
  await app.act('send')
  assert.ok(app.data.deptNotice && !app.data.recommended)
  assert.deepEqual(app.data.alternatives.map(dept => dept.id), [1, 3])
  await app.act('chooseDepartment', { id: 99 })
  assert.equal(app.calls.length, 2)
  await app.act('chooseDepartment', { id: internal.id })
  assert.equal(app.data.step, 3)
})

test('日期与时段尊重服务端排序，刷新失败保留筛选和重试机会', async () => {
  const app = await toDoctors(choosing, null, { ...choosing, revision: 5, slots: [later] })
  assert.deepEqual(app.data.slots.map(row => row.id), [10, 8])
  await app.act('chooseDate', { date: later.date })
  assert.equal(app.data.slots[0].id, later.id)
  await app.act('choosePeriod', { period: '下午' })
  await app.act('refresh')
  assert.ok(app.data.error && !app.data.locked)
  await app.act('refresh')
  assert.equal(app.data.total, 1)
  assert.equal(app.data.period, '下午')
  assert.equal(app.data.date, later.date)
})

test('满号不计入总数，区分时段无号和整科无号，均可恢复', async () => {
  const full = { ...later, remaining: 0 }
  const app = await toDoctors({ ...choosing, slots: [first, full] },
    { ...choosing, revision: 5, slots: [full] }, { ...choosing, revision: 6 })
  await app.act('choosePeriod', { period: '下午' })
  assert.equal(app.data.total, 1)
  assert.equal(app.data.slots.length, 0)
  await app.act('chooseSlot', { id: full.id })
  assert.equal(app.calls.length, 5)
  await app.act('choosePeriod', { period: '全部' })
  assert.equal(app.data.slots.length, 1)
  await app.act('refresh')
  assert.equal(app.data.total, 0)
  assert.equal(app.data.slots.length, 0)
  await app.act('refresh')
  assert.equal(app.data.total, 3)
})

test('返回重选后标明上次选择，换科后只显示新排班，不允许旧确认', async () => {
  const slot = { ...first, id: 75, departmentId: 3, doctorName: '模拟丙' }
  const app = await toReview({ ...choosing, department: skin, revision: 6, slots: [slot] })
  await app.act('back')
  await app.act('confirm')
  assert.equal(app.data.step, 3)
  await app.act('back')
  assert.equal(app.data.lastChoice, '内科')
  assert.ok(app.data.recommended.chosen)
  await app.act('chooseDepartment', { id: skin.id })
  assert.deepEqual(app.data.slots.map(s => s.id), [75])
  assert.ok(!app.data.canConfirm)
  await app.act('back')
  assert.ok(!app.data.recommended.chosen && app.data.alternatives[0].chosen)
  assert.equal(app.calls.filter(c => c.path === 'confirm').length, 0)
})

test('丢失确认响应只允许补查，核验失败可再查，成功恢复同一回执', async () => {
  const app = await toReview(null, { statusCode: 503 }, booked)
  await app.act('confirm')
  assert.ok(app.data.needsSync && !app.data.receiptNumber && !app.data.canConfirm)
  await app.act('confirm')
  await app.act('back')
  assert.equal(app.data.step, 4)
  await app.act('sync')
  assert.ok(app.data.needsSync && app.data.error)
  app.tap('sync')
  app.tap('sync')
  await app.settle()
  assert.deepEqual(app.calls.slice(6).map(c => c.method + ' ' + c.path), ['POST confirm', 'GET state', 'GET state'])
  assert.equal(app.data.receiptNumber, receipt.number)
  assert.ok(!app.data.needsSync)
})

test('确认超时，核验仍待确认时只在再次点击后用原编号提交', async () => {
  const app = await toReview(null, pending, booked)
  await app.act('confirm')
  await app.act('sync')
  assert.ok(app.data.canConfirm && !app.data.needsSync)
  assert.equal(app.calls.length, 8)
  await app.act('confirm')
  assert.deepEqual(app.calls[8].data, app.calls[6].data)
  assert.equal(app.data.receiptNumber, receipt.number)
})

for (const [label, value] of [
  ['缺少回执', null], ['错号源', { ...receipt, slotId: 999 }],
  ['金额不符', { ...receipt, fee: 99 }], ['确认编号冒充流水号', { ...receipt, number: pending.confirmationId }],
]) {
  test(label + '时禁止显示成功或重新挂号', async () => {
    const app = await toReview({ ...booked, receipt: value })
    await app.act('confirm')
    assert.ok(app.data.needsSync && !app.data.receiptNumber && !app.data.canConfirm)
    await app.act('confirm')
    assert.equal(app.calls.length, 7)
  })
}

test('回执与新返回的班次彼此吻合，但和用户确认的班次不符时仍需核验', async () => {
  const otherReceipt = { ...receipt, slotId: second.id, doctorName: second.doctorName }
  const app = await toReview({ ...booked, selected: second, receipt: otherReceipt }, booked)
  await app.act('confirm')
  assert.ok(app.data.needsSync && !app.data.receiptNumber)
  await app.act('sync')
  assert.equal(app.data.receiptNumber, receipt.number)
  assert.equal(app.data.details.doctorName, first.doctorName)
})

test('409 后查询新状态，失效号源不能继续确认', async () => {
  const app = await toReview({ statusCode: 409 }, { ...choosing, revision: 6, slots: [] })
  await app.act('confirm')
  assert.equal(app.calls.at(-1).path, 'state')
  assert.equal(app.data.step, 3)
  assert.equal(app.data.total, 0)
  assert.ok(!app.data.canConfirm)
})

test('冲突补查仍待确认时先重选班次，新确认不能沿用旧编号', async () => {
  const refreshed = { ...pending, revision: 6 }
  const other = { ...pending, selected: second, revision: 7, confirmationId: randomUUID() }
  const newReceipt = { ...receipt, slotId: second.id, doctorName: second.doctorName }
  const app = await toReview({ statusCode: 409 }, refreshed, other, {
    ...other, phase: 'BOOKED', revision: 8, receipt: newReceipt,
  })
  await app.act('confirm')
  assert.ok(app.data.step === 3 && !app.data.canConfirm)
  await app.act('confirm')
  assert.equal(app.calls.length, 8)
  await app.act('chooseSlot', { id: second.id })
  await app.act('confirm')
  const latest = app.calls.at(-1).data
  assert.ok(latest.revision === 7 && latest.confirmationId === other.confirmationId)
  assert.equal(app.data.details.doctorName, second.doctorName)
  assert.equal(app.data.receiptNumber, receipt.number)
})

test('医生列表发生冲突且补查失败时只能核对，不能继续选号', async () => {
  const app = await toDoctors(choosing, { statusCode: 409 }, null, { ...choosing, revision: 5 })
  await app.act('refresh')
  assert.ok(app.data.error && app.data.needsSync)
  await app.act('chooseSlot', { id: 10 })
  await app.act('refresh')
  assert.equal(app.calls.length, 7)
  await app.act('sync')
  assert.equal(app.calls.at(-1).path, 'state')
  assert.ok(!app.data.locked && !app.data.needsSync)
})

test('改选后不能用其他科室的排班覆盖界面，刷新时也不得夹带选择', async () => {
  const mixed = { ...choosing, department: skin, revision: 5 }
  const app = await toDoctors(choosing, mixed, { ...choosing, revision: 5 })
  await app.act('back')
  await app.act('chooseDepartment', { id: skin.id })
  assert.ok(app.data.step === 2 && app.data.error && !app.data.slots.length)
  await app.act('chooseSlot', { id: first.id })
  assert.equal(app.calls.length, 6)
  app.tap('chooseDepartment', { id: internal.id })
  app.tap('chooseDepartment', { id: skin.id })
  await app.settle()
  assert.equal(app.calls.length, 7)
  assert.equal(app.data.departmentName, internal.name)
  assert.equal(app.data.step, 3)
})

test('重选医生时发生冲突并过期，未提交过确认可直接重连', async () => {
  const app = await toReview({ statusCode: 409 }, { statusCode: 401 }, session())
  await app.act('back')
  await app.act('refresh')
  assert.ok(!app.data.phase && !app.data.canConfirm && !app.data.details)
  assert.ok(!app.data.needsManualCheck)
  assert.match(app.data.error, /会话已过期，请重新开始导诊/)
  await app.act('connect')
  assert.equal(app.data.phase, 'ASKING')
  assert.ok(!app.calls.at(-1).header?.Authorization)
})

for (const [reason, beforeExpiry] of [
  ['直接过期', []], ['冲突补查', [{ statusCode: 409 }]], ['响应丢失后多次核验', [null, { statusCode: 503 }]],
]) {
  test('确认时' + reason + '且会话失效，明确核对后方可重开', async () => {
    const app = await toReview(...beforeExpiry, { statusCode: 401 }, session())
    await app.act('confirm')
    if (beforeExpiry[0] === null) {
      await app.act('sync')
      await app.act('sync')
    }
    assert.ok(!app.data.phase && !app.data.needsSync && !app.data.receiptNumber && !app.data.details)
    assert.ok(app.data.needsManualCheck && !app.data.canConfirm)
    assert.match(app.data.error, /请先联系维护者核对挂号结果，避免重复挂号/)
    for (const action of ['confirm', 'sync', 'back', 'restart', 'connect']) await app.act(action)
    assert.equal(app.calls.length, 7 + beforeExpiry.length)
    assert.equal(app.calls.filter(call => call.path === 'confirm').length, 1)
    await app.act('restartAfterCheck')
    assert.equal(app.calls.at(-1).path, 'sessions')
    assert.ok(!app.calls.at(-1).header?.Authorization)
    assert.equal(app.data.phase, 'ASKING')
    assert.ok(!app.data.needsManualCheck && !app.data.error)
  })
}

test('紧急信息进入终止页，取消重开保留当前会话，确认重开先删除旧会话', async () => {
  const urgent = { ...initial, phase: 'URGENT', revision: 1, question: '教学紧急提示' }
  const app = mock(fresh, urgent, { statusCode: 204 }, session())
  await app.act('onLoad')
  app.input('突发胸痛')
  await app.act('send')
  assert.equal(app.data.phase, 'URGENT')
  assert.equal(app.data.question, urgent.question)
  await app.act('confirm')
  app.device.confirm = false
  await app.act('restart')
  assert.equal(app.calls.length, 2)
  app.device.confirm = true
  await app.act('restart')
  assert.deepEqual(app.calls.slice(-2).map(c => c.method), ['DELETE', 'POST'])
  assert.equal(app.data.phase, 'ASKING')
  assert.ok(!app.data.hasInfo && !app.data.receiptNumber)
})

test('卸载后迟到的回复不能再写入页面', async () => {
  const app = mock(fresh, asking)
  await app.act('onLoad')
  app.tap('quick', { text: '咳嗽' })
  app.tap('onUnload')
  const writes = app.device.writes
  await app.settle()
  assert.equal(app.device.writes, writes)
})
