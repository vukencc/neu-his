// Codex 辅助实现。将服务端状态投影为页面所需的最小字段，保留排班返回顺序。
const { steps } = require('./state')

const fields = [
  ['symptom', '主诉', '请描述模拟症状，例如“咳嗽”', ['咳嗽', '喉咙痛', '眼睛痒'], ['皮疹', '牙疼', '扭伤']],
  ['duration', '持续时长', '输入持续时间，例如“3天”', ['今天', '3天', '1周'], ['2小时', '2天', '1个月']],
  ['extra', '伴随情况', '输入伴随情况，没有可填“没有”', ['没有', '发热', '头痛'], ['鼻塞', '咽痛', '腹痛']],
]
// 与 docs/schedule.md 和 Web 端的教学专长相同，不用于诊断或推算号源。
const scopes = {
  内科: ['呼吸与咳嗽', '消化与腹痛', '心血管与血压'],
  外科: ['普外与腹部不适', '外伤与伤口', '外伤与扭伤'],
  皮肤科: ['湿疹与瘙痒', '皮疹与痤疮', '皮肤过敏'],
  耳鼻喉科: ['鼻炎与鼻塞', '咽喉与声音', '耳鸣与听力'],
  眼科: ['眼睛痒与干眼', '视力与屈光', '眼底与视觉'],
  口腔科: ['牙体与牙痛', '牙周与牙龈', '口腔黏膜'],
}

function startView() {
  return {
    steps: ['描述症状', '选择科室', '选择医生', '确认挂号'],
    step: 1, phase: '', question: '', locked: false, pending: '', needsSync: false, error: '',
    badge: { kind: 'pending', label: '' }, canRestart: false, focusInput: false, needsManualCheck: false,
    input: '', history: [], options: [], placeholder: '', retry: false,
    answered: 0, summary: [], missingHint: '', hasInfo: false,
    recommended: null, alternatives: [], lastChoice: '', deptNotice: '', departmentName: '',
    periods: ['全部', '上午', '下午'], period: '全部', dates: [], date: '', slots: [], total: 0,
    canConfirm: false, details: null, receiptNumber: '', copyMessage: '', manualCopy: '',
  }
}

function addTurn(session, current) {
  const last = session.state
  if (!last || last.phase !== 'ASKING' || current.phase !== 'ASKING') return
  const answers = fields.filter(([key]) => current[key].trim() && last[key] !== current[key])
    .map(([key, label]) => (key === 'extra' ? label + '：' : '') + current[key].trim())
  if (answers.length) session.history.push({ key: current.revision, question: last.question, answer: answers.join(' · ') })
}

function intake(view, session) {
  const s = session.state
  view.summary = fields.map(([key, label]) => ({ key, label, value: s[key].trim() }))
  const missing = view.summary.filter(item => !item.value)
  view.answered = fields.length - missing.length
  view.hasInfo = view.answered > 0
  if (missing.length) {
    view.missingHint = '还需补充' + missing.map(item => item.label).join('、')
    const field = fields.find(([key]) => key === missing[0].key)
    view.placeholder = field[2]
    view.options = field[session.alternate ? 4 : 3]
  } else view.placeholder = '三项信息已齐全，可继续补充模拟描述'
  if (view.step === 1) {
    view.history = session.history
    view.input = session.draft
    view.retry = !!session.retryText && !session.needsSync
  }
}

function departments(view, s) {
  for (const { id, name } of s.departments) {
    const chosen = !!s.department && id === s.department.id
    const dept = { id, name, chosen, scopes: scopes[name] || [] }
    if (chosen) view.lastChoice = name
    if (s.recommended && s.recommended.id === id) view.recommended = dept
    else view.alternatives.push(dept)
  }
  if (!s.departments.length) view.deptNotice = '暂无可选科室，请稍后重试或重新导诊。'
  else if (!view.recommended) view.deptNotice = (s.recommended ? 'AI 推荐已失效' : '本次暂无 AI 推荐') + '，请从下方选择科室。'
  view.badge.label = view.lastChoice ? '重新选科' : '待选择'
}

function schedule(view, session) {
  const s = session.state
  view.period = session.period
  const available = s.slots.filter(slot => slot.remaining > 0)
  view.total = available.length
  const matches = available.filter(slot => view.period === '全部' || slot.period.includes(view.period))
  const days = [...new Set(matches.map(slot => slot.date))]
  view.dates = days.map(date => ({
    date, label: date.slice(5).replace('-', '/'),
    weekday: '周' + '日一二三四五六'[new Date(date + 'T00:00:00Z').getUTCDay()],
  }))
  view.date = days.includes(session.date) ? session.date : days[0] || ''
  view.slots = matches.filter(slot => slot.date === view.date)
    .map(({ id, doctorName, title, specialty, date, period, remaining, fee }) => ({
      id, doctorName, title: title || '', specialty: specialty || '', date, period, remaining, price: fee.toFixed(2),
    }))
  if (!view.slots.length) view.badge = { label: view.total ? view.period + '无号' : '本科无号', kind: 'sync' }
  else view.badge.label = view.period === '全部' ? '待选择号源' : '已筛选：' + view.period
}

function review(view, s) {
  const booked = s.phase === 'BOOKED'
  const item = booked ? s.receipt : s.selected
  view.details = {
    departmentName: view.departmentName, doctorName: item.doctorName,
    date: item.date, period: item.period, price: item.fee.toFixed(2), title: item.title || '',
  }
  if (booked) {
    view.receiptNumber = item.number
    view.badge = { label: '已完成', kind: 'done' }
  } else {
    view.canConfirm = !view.locked && s.phase === 'PENDING'
    view.badge.label = '待确认'
  }
}

function render(session) {
  const view = startView()
  const { state, pending, needsSync, error } = session
  Object.assign(view, { pending, needsSync, error, locked: !!pending || needsSync })
  if (session.needsManualCheck) return { ...view, step: 4, locked: true, needsManualCheck: true }
  if (!state) return view
  view.phase = state.phase
  view.question = state.question
  view.step = session.backStep || steps[state.phase]
  view.canRestart = state.phase !== 'BOOKED' && (!!state.symptom || state.phase !== 'ASKING')
  view.departmentName = state.department ? state.department.name : ''
  if (view.step <= 2 && state.phase !== 'URGENT') intake(view, session)
  if (view.step === 2) departments(view, state)
  if (view.step === 3) schedule(view, session)
  if (view.step === 4) review(view, state)
  if (needsSync) view.badge = { label: view.step === 4 ? '待核验' : '待核对', kind: 'sync' }
  else if (pending) view.badge = { label: pending === 'confirm' ? '提交中' : '更新中', kind: 'submitting' }
  return view
}

function receiptText(view) {
  const d = view.details
  return [
    '云诊 AI 导诊 · 教学模拟挂号回执（仅供教学模拟，不具备真实就诊效力）',
    '挂号编号：' + view.receiptNumber, '就诊科室：' + d.departmentName,
    '出诊医生：' + d.doctorName, '就诊日期：' + d.date,
    '出诊时段：' + d.period, '模拟挂号费：¥' + d.price,
  ].join('\n')
}

module.exports = { startView, addTurn, render, receiptText }
