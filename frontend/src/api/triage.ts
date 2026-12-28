// Codex 辅助实现。服务端决定每一步的可选范围和状态，浏览器只保留当前页面的会话。
import axios from 'axios'
import { computed, onBeforeUnmount, onMounted, ref, shallowRef } from 'vue'

export type Department = { id: number; name: string }
export type Slot = {
  id: number; departmentId: number; doctorName: string; title: string; specialty: string
  date: string; period: string; remaining: number; fee: number
}
export type Receipt = Pick<Slot, 'doctorName' | 'date' | 'period' | 'fee'> & {
  number: string; departmentName: string; slotId: number
}
export type State = {
  revision: number
  phase: 'ASKING' | 'RECOMMENDED' | 'CHOOSING' | 'PENDING' | 'BOOKED' | 'URGENT'
  question: string
  symptom: string
  duration: string
  extra: string
  recommended: Department | null
  department: Department | null
  departments: Department[]
  slots: Slot[]
  selected: Slot | null
  confirmationId: string | null
  receipt: Receipt | null
}
type Operation = 'sessions' | 'messages' | 'departments/select' | 'slots/select' | 'confirm' | 'state' | 'reset'
const phases = { ASKING: 1, RECOMMENDED: 2, CHOOSING: 3, PENDING: 4, BOOKED: 4, URGENT: 1 }
const identified = (row: { id: number } | null) => !!row && Number.isSafeInteger(row.id) && row.id > 0
const validTime = (slot: Slot | Receipt) =>
  !!slot.doctorName && /^\d{4}-\d{2}-\d{2}$/.test(slot.date) && !Number.isNaN(Date.parse(slot.date))
  && !!slot.period && Number.isFinite(slot.fee) && slot.fee >= 0

function validated(data: State): State {
  if (!data || !Object.hasOwn(phases, data.phase) || !Number.isSafeInteger(data.revision)
      || ![data.question, data.symptom, data.duration, data.extra].every(value => typeof value === 'string')
      || !Array.isArray(data.departments) || !Array.isArray(data.slots)
      || data.departments.some(d => !identified(d) || !d.name)) throw new Error()
  if (data.phase === 'RECOMMENDED' && !data.departments.some(d => d.id === data.recommended?.id)) throw new Error()
  if (['CHOOSING', 'PENDING'].includes(data.phase)
      && (!identified(data.department) || !data.department?.name || data.slots.some(s => !identified(s) || !validTime(s)
        || s.departmentId !== data.department?.id || !Number.isSafeInteger(s.remaining)))) throw new Error()
  if (data.phase === 'PENDING' && (!data.confirmationId || !data.selected || !identified(data.selected)
      || !validTime(data.selected) || data.selected.departmentId !== data.department?.id)) throw new Error()
  if (data.phase === 'BOOKED') {
    const { receipt, selected } = data
    if (!receipt?.number || !receipt.departmentName || !validTime(receipt) || !Number.isSafeInteger(receipt.slotId)) {
      throw new Error()
    }
    if (selected && (receipt.slotId !== selected.id || receipt.doctorName !== selected.doctorName
        || receipt.date !== selected.date || receipt.period !== selected.period || receipt.fee !== selected.fee
        || receipt.departmentName !== data.department?.name)) throw new Error()
  }
  return data
}

export function useTriage() {
  const state = shallowRef<State>()
  const pending = ref<Operation>()
  const error = ref('')
  const needsSync = ref(false)
  const needsManualCheck = ref(false)
  const previous = ref<2 | 3>()
  const step = computed(() => needsManualCheck.value ? 4 : previous.value ?? (state.value ? phases[state.value.phase] : 1))
  let token = ''
  let controller = new globalThis.AbortController()

  function clear() {
    // 确认可能已写入。清空凭据前保留核验提示，页面从浏览器缓存恢复时也不能自动重开。
    if (step.value === 4 && (pending.value === 'confirm' || pending.value === 'state' || needsSync.value)) {
      needsManualCheck.value = true
    }
    controller.abort()
    controller = new globalThis.AbortController()
    token = ''
    state.value = previous.value = pending.value = undefined
    needsSync.value = false
    error.value = ''
  }

  function expired() {
    clear()
    if (!needsManualCheck.value) error.value = '会话已过期，请重新开始导诊。'
  }

  async function run(op: Operation, fields: Record<string, string | number | boolean> = {}) {
    if (pending.value || needsManualCheck.value || (needsSync.value && op !== 'state')) return
    const { signal } = controller
    pending.value = op
    error.value = ''
    const send = async (endpoint: string, method: 'get' | 'post' | 'delete', data?: unknown) =>
      (await axios.request({
        url: '/api/v1/triage/' + endpoint, method, data, signal, timeout: 24000,
        headers: { ...(token ? { Authorization: 'Bearer ' + token } : {}), 'Cache-Control': 'no-store' },
      })).data
    try {
      if (op === 'reset') {
        if (token) {
          try { await send('sessions/current', 'delete') }
          catch (e) { if (!axios.isAxiosError(e) || e.response?.status !== 401) throw e }
        }
        if (signal.aborted) return
        token = ''
        state.value = previous.value = undefined
        needsSync.value = false
      }
      if (!token) {
        const fresh = await send('sessions', 'post', {})
        if (signal.aborted) return
        if (!fresh?.token || fresh.state?.phase !== 'ASKING') throw new Error()
        state.value = validated(fresh.state)
        token = fresh.token
      } else {
        const data = op === 'state' ? await send('state', 'get')
          : await send(op, 'post', { revision: state.value?.revision, ...fields })
        if (signal.aborted) return
        const next = validated(data)
        if (op === 'confirm' && next.phase !== 'BOOKED') throw new Error()
        state.value = next
      }
      previous.value = undefined
      needsSync.value = false
    } catch (e) {
      if (signal.aborted) return
      const response = axios.isAxiosError(e) ? e.response : undefined
      const status = response?.status
      const code = response?.data?.code
      if (status === 401) return expired()
      if (status === 409 && op !== 'state' && op !== 'reset') {
        needsSync.value = true
        try {
          const latest = await send('state', 'get')
          if (signal.aborted) return
          state.value = validated(latest)
          previous.value = undefined
          needsSync.value = false
          if (state.value.phase !== 'BOOKED') {
            error.value = '会话或号源已更新，请按最新信息重新选择。'
            if (state.value.phase === 'PENDING') previous.value = 3
          }
          return
        } catch (syncError) {
          if (signal.aborted) return
          if (axios.isAxiosError(syncError) && syncError.response?.status === 401) return expired()
        }
      }
      if (op === 'confirm' || op === 'state' || needsSync.value) {
        needsSync.value = true
        error.value = '暂时无法确认最新状态，请先核对，避免重复提交。'
      } else if (status === 503 || code === 'MODEL_INVALID') {
        error.value = 'AI 导诊暂不可用，请检查模型服务后重试。'
      } else if (status === 429) {
        error.value = '当前请求较多，请稍后再试。'
      } else if (!token) {
        error.value = '暂时无法连接导诊服务，请稍后重试。'
      } else if (code === 'UNKNOWN_SYMPTOM') {
        error.value = '未能识别模拟症状。请试试下方示例，或输入“皮疹”“扭伤”等描述。'
      } else if (code === 'MISSING_INPUT') {
        error.value = state.value?.duration ? '请填写伴随症状，或选择“没有”。' : '请填写持续时间，例如“3天”。'
      } else if (status === 400 || status === 422) {
        error.value = op === 'messages' ? '请按提示使用简短的模拟描述，不要输入个人信息。' : '请核对当前选择后再试。'
      } else {
        error.value = '未能完成这一步，请检查网络后重试。'
      }
    } finally {
      if (!signal.aborted) pending.value = undefined
    }
  }

  function confirmBooking() {
    const current = state.value
    if (step.value !== 4 || current?.phase !== 'PENDING' || !current.confirmationId) return
    return run('confirm', { confirmationId: current.confirmationId, confirmed: true })
  }

  function back(to: 2 | 3) {
    if (pending.value || needsSync.value || to >= step.value || state.value?.phase === 'BOOKED') return
    error.value = ''
    previous.value = to
  }

  const start = () => run('sessions')
  function restartAfterCheck() {
    if (!needsManualCheck.value) return
    needsManualCheck.value = false
    return start()
  }
  const resume = () => { if (!token && !pending.value) start() }
  onMounted(() => {
    globalThis.addEventListener('pagehide', clear)
    globalThis.addEventListener('pageshow', resume)
    start()
  })
  onBeforeUnmount(() => {
    globalThis.removeEventListener('pagehide', clear)
    globalThis.removeEventListener('pageshow', resume)
    clear()
  })

  return { state, step, pending, error, needsSync, needsManualCheck, restartAfterCheck, run, confirmBooking, back }
}
