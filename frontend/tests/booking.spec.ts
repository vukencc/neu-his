// AI 辅助编写。覆盖 D5（T07）预约确认、状态区分、中断核验、回执校验与复制降级用例，仅使用虚构教学数据。
import axios from 'axios'
import { createApp, h, nextTick } from 'vue'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import App from '../src/App.vue'
import type { Receipt, Slot, State } from '../src/api/triage'
import BookingReview from '../src/features/booking/BookingReview.vue'

const department = { id: 1, name: '内科' }
const slotA: Slot = {
  id: 42,
  departmentId: 1,
  doctorName: '模拟林沐',
  title: '主治医师',
  specialty: '呼吸与咳嗽',
  date: '2030-08-21',
  period: '上午 08:30–10:00',
  remaining: 2,
  fee: 15,
}
const slotB: Slot = {
  id: 43,
  departmentId: 1,
  doctorName: '模拟周清',
  title: '副主任医师',
  specialty: '气道评估',
  date: '2030-08-21',
  period: '下午 14:00–15:30',
  remaining: 4,
  fee: 20,
}

const initial: State = {
  revision: 0,
  phase: 'ASKING',
  question: '主要症状是什么？',
  symptom: '',
  duration: '',
  extra: '',
  recommended: null,
  department: null,
  departments: [],
  slots: [],
  selected: null,
  confirmationId: null,
  receipt: null,
}
const duration: State = { ...initial, revision: 1, symptom: '模拟咳嗽', question: '持续多久了？' }
const extra: State = { ...duration, revision: 2, duration: '3天', question: '有伴随症状吗？' }
const recommended: State = {
  ...extra,
  revision: 3,
  phase: 'RECOMMENDED',
  extra: '无伴随不适',
  question: '推荐内科。',
  recommended: department,
  departments: [department],
}
const choosing: State = {
  ...recommended,
  revision: 4,
  phase: 'CHOOSING',
  question: '请选择可用号源。',
  department,
  slots: [slotA, slotB],
}
const confirmationIdA = 'confirm-demo-slot-42'
const confirmationIdB = 'confirm-demo-slot-43'
const pendingA: State = {
  ...choosing,
  revision: 5,
  phase: 'PENDING',
  selected: slotA,
  confirmationId: confirmationIdA,
}
const receiptA: Receipt = {
  number: 'GH-DEMO-20300821',
  slotId: slotA.id,
  departmentName: department.name,
  doctorName: slotA.doctorName,
  date: slotA.date,
  period: slotA.period,
  fee: slotA.fee,
}
const bookedA: State = {
  ...pendingA,
  revision: 6,
  phase: 'BOOKED',
  receipt: receiptA,
}
const pendingB: State = {
  ...choosing,
  revision: 6,
  phase: 'PENDING',
  selected: slotB,
  confirmationId: confirmationIdB,
}
const bookedB: State = {
  ...pendingB,
  revision: 7,
  phase: 'BOOKED',
  receipt: {
    number: 'GH-DEMO-20300822',
    slotId: slotB.id,
    departmentName: department.name,
    doctorName: slotB.doctorName,
    date: slotB.date,
    period: slotB.period,
    fee: slotB.fee,
  },
}

const sessionToken = 'demo-session-token-never-display'
const request = vi.fn()
let root: HTMLDivElement
let mounted: ReturnType<typeof createApp> | null = null
const originalClipboard = Object.getOwnPropertyDescriptor(globalThis.navigator, 'clipboard')

function setClipboard(value: unknown) {
  Object.defineProperty(globalThis.navigator, 'clipboard', {
    value,
    configurable: true,
    writable: true,
  })
}

async function settle() {
  await new Promise(resolve => setTimeout(resolve, 0))
  await nextTick()
}

function button(label: string) {
  const item = [...root.querySelectorAll('button')].find(el => el.textContent?.trim() === label)
  if (!item) throw new Error('未找到按钮 ' + label)
  return item
}

function reply(...bodies: unknown[]) {
  for (const data of bodies) request.mockResolvedValueOnce({ data })
}

async function mountAppToReview() {
  mounted = createApp(App)
  reply({ token: sessionToken, state: initial }, duration, extra, recommended, choosing, pendingA)
  mounted.mount(root)
  await settle()
  for (const label of ['咳嗽', '3天', '没有', '查看出诊医生']) {
    button(label).click()
    await settle()
  }
  const selectButtons = [...root.querySelectorAll('button')].filter(el => el.textContent?.trim() === '选择')
  selectButtons[0].click()
  await settle()
}

beforeEach(() => {
  request.mockReset()
  vi.spyOn(axios, 'request').mockImplementation(request)
  root = document.createElement('div')
  document.body.appendChild(root)
})

afterEach(() => {
  mounted?.unmount()
  mounted = null
  root.remove()
  if (originalClipboard) {
    Object.defineProperty(globalThis.navigator, 'clipboard', originalClipboard)
  } else {
    delete (globalThis.navigator as { clipboard?: unknown }).clipboard
  }
})

describe('T07 预约确认与教学模拟回执', () => {
  it('选择号源不触发挂号；提交中显示提示并防连点；成功后复制完整教学回执且排除问询与凭据', async () => {
    const writeText = vi.fn().mockResolvedValue(undefined)
    setClipboard({ writeText })

    await mountAppToReview()
    expect(request.mock.calls.filter(([cfg]) => cfg.url.endsWith('/confirm'))).toHaveLength(0)
    expect(root.textContent).toContain('待确认')
    expect(root.textContent).not.toContain('模拟挂号成功')
    expect(root.innerHTML).not.toContain(sessionToken)
    expect(root.innerHTML).not.toContain(confirmationIdA)

    let releaseConfirm!: (value: { data: State }) => void
    request.mockReturnValueOnce(new Promise(resolve => { releaseConfirm = resolve }))

    const confirmBtn = button('确认模拟挂号')
    confirmBtn.click()
    confirmBtn.click()
    await nextTick()

    expect(request.mock.calls.filter(([cfg]) => cfg.url.endsWith('/confirm'))).toHaveLength(1)
    expect(root.textContent).toContain('提交中')
    expect(root.querySelector('.review [role="status"]')?.textContent).toContain('正在提交模拟挂号')
    expect(root.textContent).not.toContain('尚未扣号')
    expect(root.querySelector('.review .lead')).toBeNull()
    expect(button('正在提交…').disabled).toBe(true)
    expect(button('重选医生').disabled).toBe(true)

    releaseConfirm({ data: bookedA })
    await settle()

    expect(root.textContent).toContain('已完成')
    expect(root.textContent).toContain('模拟挂号成功')
    expect(root.querySelector('.review .lead')?.textContent).toContain('不具备真实就诊效力')
    expect(root.textContent).toContain(receiptA.number)
    expect(root.querySelector('.confirm')).toBeNull()

    button('复制完整回执').click()
    await settle()
    expect(writeText).toHaveBeenCalledTimes(1)
    const copiedReceipt = writeText.mock.calls[0][0] as string
    for (const expected of [
      '教学模拟',
      receiptA.number,
      receiptA.departmentName,
      receiptA.doctorName,
      receiptA.date,
      receiptA.period,
      '¥15.00',
    ]) {
      expect(copiedReceipt).toContain(expected)
    }
    for (const forbidden of [
      sessionToken,
      confirmationIdA,
      bookedA.symptom,
      bookedA.duration,
      bookedA.extra,
      bookedA.question,
    ]) {
      expect(copiedReceipt).not.toContain(forbidden)
    }
    expect(root.textContent).toContain('已复制完整教学模拟回执')

    button('复制编号').click()
    await settle()
    expect(writeText).toHaveBeenLastCalledWith(receiptA.number)
  })

  it('重选医生并切换号源后，确认只发送新确认编号而不复用旧编号', async () => {
    await mountAppToReview()
    button('重选医生').click()
    await settle()

    reply(pendingB, bookedB)
    const selectButtons = [...root.querySelectorAll('button')].filter(el => el.textContent?.trim() === '选择')
    selectButtons[1].click()
    await settle()

    expect(root.textContent).toContain(slotB.doctorName)
    button('确认模拟挂号').click()
    await settle()

    const confirmCall = request.mock.calls.find(([cfg]) => cfg.url.endsWith('/confirm'))
    expect(confirmCall?.[0].data).toEqual({
      revision: 6,
      confirmationId: confirmationIdB,
      confirmed: true,
    })
    expect(root.textContent).toContain('GH-DEMO-20300822')
  })

  it('号源失效（409）后自动核对状态，仅保留仍可预约的班次', async () => {
    await mountAppToReview()
    request.mockRejectedValueOnce({
      isAxiosError: true,
      response: { status: 409, data: { code: 'SLOT_UNAVAILABLE', message: '号源已约满' } },
    })
    reply({ ...choosing, revision: 6, slots: [{ ...slotA, remaining: 0 }, slotB] })

    button('确认模拟挂号').click()
    await settle()

    expect(request.mock.calls.at(-1)?.[0]).toMatchObject({ url: '/api/v1/triage/state', method: 'get' })
    expect(root.textContent).toContain('会话或号源已更新')
    expect(root.querySelector('.confirm')).toBeNull()
    const selectButtons = [...root.querySelectorAll('button')].filter(el => el.textContent?.trim() === '选择')
    // Codex 同步 T06 的满号过滤规则，核对剩余班次确实属于另一位可预约医生。
    expect(selectButtons).toHaveLength(1)
    expect(root.querySelector('.slot-list')?.textContent).not.toContain(slotA.doctorName)
    expect(selectButtons[0].closest('.doctor')?.textContent).toContain(slotB.doctorName)
    expect(selectButtons[0].disabled).toBe(false)
  })

  it('确认响应丢失后展示待核验并禁止自动重发；点击核对最新状态恢复同一回执且可复制', async () => {
    const writeText = vi.fn().mockResolvedValue(undefined)
    setClipboard({ writeText })

    await mountAppToReview()
    request.mockRejectedValueOnce(new Error('network lost'))
    reply(bookedA)

    button('确认模拟挂号').click()
    await settle()

    expect(root.textContent).toContain('待核验')
    expect(root.textContent).toContain('结果待核验')
    expect(root.querySelectorAll('[role="alert"]')).toHaveLength(1)
    expect(root.querySelector('.review .lead')).toBeNull()
    expect(button('核对最新状态').closest('.status-banner.is-sync[role="alert"]')).not.toBeNull()
    expect(root.textContent).not.toContain('尚未扣号')
    expect(root.textContent).not.toContain('模拟挂号成功')
    expect(button('确认模拟挂号').disabled).toBe(true)
    expect(button('重选医生').disabled).toBe(true)
    expect(request.mock.calls.filter(([cfg]) => cfg.url.endsWith('/confirm'))).toHaveLength(1)

    button('核对最新状态').click()
    await settle()

    expect(request.mock.calls.filter(([cfg]) => cfg.url.endsWith('/state'))).toHaveLength(1)
    expect(request.mock.calls.filter(([cfg]) => cfg.url.endsWith('/confirm'))).toHaveLength(1)
    expect(root.textContent).toContain('已完成')
    expect(root.textContent).toContain(receiptA.number)

    button('复制完整回执').click()
    await settle()
    expect(writeText).toHaveBeenCalledTimes(1)
    expect(writeText.mock.calls[0][0]).toContain(receiptA.number)
  })

  it('核对期间防止连击，查询失败后仍能再次核对且不重发挂号', async () => {
    await mountAppToReview()
    request.mockRejectedValueOnce(new Error('timeout'))
    button('确认模拟挂号').click()
    await settle()

    let rejectSync!: (reason: Error) => void
    request.mockReturnValueOnce(new Promise((_, reject) => { rejectSync = reject }))
    const syncButton = button('核对最新状态')
    syncButton.click()
    syncButton.click()
    await nextTick()

    expect(request.mock.calls.filter(([cfg]) => cfg.url.endsWith('/state'))).toHaveLength(1)
    expect(request.mock.calls.at(-1)?.[0].method).toBe('get')
    expect(button('正在核对…').disabled).toBe(true)
    expect(syncButton.getAttribute('aria-busy')).toBe('true')
    expect(button('确认模拟挂号').disabled).toBe(true)
    expect(root.textContent).not.toContain('尚未扣号')

    rejectSync(new Error('offline'))
    await settle()
    expect(root.querySelectorAll('[role="alert"]')).toHaveLength(1)
    expect(root.querySelector('.review [role="alert"]')?.textContent).toContain('暂时无法确认最新状态')
    expect(button('核对最新状态').disabled).toBe(false)
    expect(button('确认模拟挂号').disabled).toBe(true)
    expect(button('重选医生').disabled).toBe(true)
    expect(root.textContent).not.toContain('尚未扣号')

    reply(bookedA)
    button('核对最新状态').click()
    await settle()
    expect(root.querySelector('[role="alert"]')).toBeNull()
    expect(root.querySelector('.receipt-code')?.textContent).toBe(receiptA.number)
    expect(request.mock.calls.filter(([cfg]) => cfg.url.endsWith('/confirm'))).toHaveLength(1)
    expect(request.mock.calls.filter(([cfg]) => cfg.url.endsWith('/state'))).toHaveLength(2)
  })

  it('响应丢失后核对最新状态仍为 PENDING 时，允许本人用原确认编号重新确认', async () => {
    await mountAppToReview()
    request.mockRejectedValueOnce(new Error('timeout'))
    reply(pendingA, bookedA)

    button('确认模拟挂号').click()
    await settle()

    expect(root.textContent).toContain('待核验')
    expect(button('确认模拟挂号').disabled).toBe(true)

    button('核对最新状态').click()
    await settle()

    expect(root.textContent).not.toContain('结果待核验')
    expect(button('确认模拟挂号').disabled).toBe(false)

    button('确认模拟挂号').click()
    await settle()

    const confirmCalls = request.mock.calls.filter(([cfg]) => cfg.url.endsWith('/confirm'))
    expect(confirmCalls).toHaveLength(2)
    expect(confirmCalls[0][0].data).toEqual(confirmCalls[1][0].data)
    expect(confirmCalls[1][0].data).toEqual({
      revision: 5,
      confirmationId: confirmationIdA,
      confirmed: true,
    })
    expect(root.textContent).toContain('已完成')
    expect(root.textContent).toContain(receiptA.number)
  })

  it('收到以确认编号冒充流水号的回执时，可重新查询有效回执且不重发确认', async () => {
    await mountAppToReview()
    reply({ ...bookedA, receipt: { ...receiptA, number: confirmationIdA } }, bookedA)
    button('确认模拟挂号').click()
    await settle()

    expect(root.querySelector('[role="alert"]')?.textContent).toContain('未获取到有效挂号回执')
    expect(root.textContent).not.toContain(confirmationIdA)
    expect(root.textContent).not.toContain('模拟挂号成功')
    expect(root.querySelector('.confirm')).toBeNull()
    button('核对最新状态').click()
    await settle()

    expect(request.mock.calls.at(-1)?.[0]).toMatchObject({ url: '/api/v1/triage/state', method: 'get' })
    expect(request.mock.calls.filter(([cfg]) => cfg.url.endsWith('/confirm'))).toHaveLength(1)
    expect(root.querySelector('.receipt-code')?.textContent).toBe(receiptA.number)
  })

  it('复制失败或缺少剪贴板权限时展示可手动选取的完整教学模拟回执', async () => {
    setClipboard({ writeText: vi.fn().mockRejectedValue(new Error('NotAllowedError')) })

    await mountAppToReview()
    reply(bookedA)
    button('确认模拟挂号').click()
    await settle()

    button('复制完整回执').click()
    await settle()

    expect(root.textContent).toContain('自动复制失败')
    const manualField = root.querySelector('textarea#manual-receipt-text') as HTMLTextAreaElement | null
    expect(manualField).not.toBeNull()
    expect(manualField?.readOnly).toBe(true)
    expect(manualField?.value).toContain('教学模拟')
    expect(manualField?.value).toContain(receiptA.number)
    expect(manualField?.value).toContain(receiptA.departmentName)
    expect(manualField?.value).toContain(receiptA.doctorName)
    expect(manualField?.value).toContain(receiptA.date)
    expect(manualField?.value).toContain(receiptA.period)
    expect(manualField?.value).toContain('¥15.00')
    expect(manualField?.value).not.toContain(sessionToken)
    expect(manualField?.value).not.toContain(confirmationIdA)
    expect(manualField?.value).not.toContain(bookedA.symptom)

    manualField?.setSelectionRange(0, 0)
    button('全选回执文本').click()
    await nextTick()
    expect(manualField?.selectionStart).toBe(0)
    expect(manualField?.selectionEnd).toBe(manualField?.value.length)
  })

  it('剪贴板对象不存在时也能降级为手动选取', async () => {
    setClipboard(undefined)
    mounted = createApp({
      render: () => h(BookingReview, { state: bookedA, locked: false, confirming: false, needsSync: false }),
    })
    mounted.mount(root)
    await nextTick()

    button('复制编号').click()
    await settle()

    expect(root.textContent).toContain('自动复制失败')
    const manualField = root.querySelector('textarea#manual-receipt-text') as HTMLTextAreaElement | null
    expect(manualField?.value).toContain(receiptA.number)
  })

  it('不凭 locked 误判待核验，且独立组件连点仅触发一次 confirm', async () => {
    const onConfirm = vi.fn()
    mounted = createApp({
      render: () => h(BookingReview, {
        state: pendingA,
        locked: true,
        confirming: false,
        needsSync: false,
        onConfirm,
      }),
    })
    mounted.mount(root)
    await nextTick()

    expect(button('确认模拟挂号').disabled).toBe(true)
    expect(root.textContent).not.toContain('待核验')
    expect(root.textContent).not.toContain('结果待核验')
    mounted.unmount()

    mounted = createApp({
      render: () => h(BookingReview, {
        state: pendingA,
        locked: false,
        confirming: false,
        needsSync: false,
        onConfirm,
      }),
    })
    mounted.mount(root)
    await nextTick()

    const confirmBtn = button('确认模拟挂号')
    confirmBtn.click()
    confirmBtn.click()
    await nextTick()
    expect(onConfirm).toHaveBeenCalledTimes(1)
  })

  it.each<[string, State]>([
    ['PENDING 阶段附带伪造回执', { ...pendingA, receipt: receiptA }],
    ['BOOKED 阶段缺少回执', { ...bookedA, receipt: null }],
    ['BOOKED 阶段用确认编号冒充流水号', { ...bookedA, receipt: { ...receiptA, number: confirmationIdA } }],
    ['BOOKED 阶段号源编号不一致', { ...bookedA, receipt: { ...receiptA, slotId: 999 } }],
    ['BOOKED 阶段日期非法', { ...bookedA, receipt: { ...receiptA, date: '2030-02-31' } }],
    ['BOOKED 阶段费用为负', { ...bookedA, receipt: { ...receiptA, fee: -1 } }],
  ])('只在 BOOKED 且回执有效时展示成功：%s', async (_label, invalidState) => {
    mounted = createApp({
      render: () => h(BookingReview, {
        state: invalidState,
        locked: false,
        confirming: false,
        needsSync: false,
      }),
    })
    mounted.mount(root)
    await nextTick()

    expect(root.textContent).not.toContain('模拟挂号成功')
    expect(root.querySelector('.receipt-code')).toBeNull()
    if (invalidState.phase === 'BOOKED') {
      expect(root.textContent).not.toContain('尚未扣号')
      expect(button('重选医生').disabled).toBe(true)
      expect(button('核对最新状态').disabled).toBe(false)
    }
  })

  it('提交中与待核验状态均不得显示“尚未扣号”，仅未提交待确认时可显示', async () => {
    mounted = createApp({
      render: () => h(BookingReview, {
        state: pendingA,
        locked: false,
        confirming: false,
        needsSync: false,
      }),
    })
    mounted.mount(root)
    await nextTick()
    expect(root.textContent).toContain('尚未扣号')
    mounted.unmount()

    mounted = createApp({
      render: () => h(BookingReview, {
        state: pendingA,
        locked: true,
        confirming: true,
        needsSync: false,
      }),
    })
    mounted.mount(root)
    await nextTick()
    expect(root.textContent).toContain('提交中')
    expect(root.textContent).not.toContain('尚未扣号')
    mounted.unmount()

    mounted = createApp({
      render: () => h(BookingReview, {
        state: pendingA,
        locked: true,
        confirming: false,
        needsSync: true,
      }),
    })
    mounted.mount(root)
    await nextTick()
    expect(root.textContent).toContain('待核验')
    expect(root.textContent).not.toContain('尚未扣号')
    expect(root.querySelector('[role="alert"]')?.textContent).toContain('避免重复提交')
  })
})
