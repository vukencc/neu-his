// Codex 辅助实现。四步共用一个页面实例，凭据、确认编号和原始响应只保留在逻辑层。
const { request, messageFor } = require('../../lib/api')
const { validate } = require('../../lib/state')
const { startView, addTurn, render, receiptText } = require('../../lib/view')

function newSession() {
  return {
    token: '', state: null, task: null, pending: '', error: '', needsSync: false, needsManualCheck: false,
    backStep: 0, history: [], alternate: false, draft: '', retryText: '', period: '全部', date: '',
  }
}

function update(page, scroll) {
  const session = page.session
  const view = render(session)
  if (view.date) session.date = view.date
  page.setData(view, () => {
    if (page.session !== session || !wx.pageScrollTo || !scroll) return
    const target = scroll === 'chat' ? { selector: '#conversation-bottom' } : { scrollTop: 0 }
    wx.pageScrollTo({ ...target, duration: 180 })
  })
}

function accept(session, result, action) {
  const current = validate(result, session.state)
  if (action === 'confirm' && current.phase !== 'BOOKED') throw new Error('INVALID_RECEIPT')
  addTurn(session, current)
  if (!session.state || !current.department || !session.state.department
      || current.department.id !== session.state.department.id || session.backStep === 2) {
    session.period = '全部'
    session.date = ''
  }
  if (current.phase !== 'ASKING') session.history = []
  session.state = current
  session.needsSync = false
  session.backStep = 0
  session.alternate = false
  session.draft = session.retryText = ''
}

async function change(page, session, action, fields) {
  if (action === 'reset') {
    try {
      await request(session, 'sessions/current')
    } catch (err) {
      if (err.status !== 401) throw err
    }
    if (page.session !== session) return
    Object.assign(session, newSession(), { pending: 'sessions' })
    update(page, 'top')
  }
  if (!session.token) {
    const result = await request(session, 'sessions', {})
    if (!result || typeof result.token !== 'string' || !result.token.trim()
        || !result.state || result.state.phase !== 'ASKING') throw new Error('INVALID_SESSION')
    if (page.session !== session) return
    accept(session, result.state, 'sessions')
    session.token = result.token
    return
  }
  const payload = action === 'state' ? undefined : { revision: session.state.revision, ...fields }
  const result = await request(session, action, payload)
  if (page.session === session) accept(session, result, action)
}

async function run(page, action, fields = {}) {
  const s = page.session
  if (!s || s.pending || s.needsManualCheck || (s.needsSync && action !== 'state')) return
  s.pending = action
  s.error = ''
  update(page)
  let scroll = 'top'
  try {
    await change(page, s, action, fields)
    if (action === 'messages' && s.state && s.state.phase === 'ASKING') scroll = 'chat'
  } catch (err) {
    if (page.session !== s) return
    // 旧版本或失效号源只补查一次。若补查也失败，只允许用户手动查询，绝不重放确认。
    if (err.status === 409 && !['state', 'reset', 'sessions'].includes(action)) {
      s.needsSync = true
      try {
        const latest = await request(s, 'state')
        if (page.session !== s) return
        accept(s, latest, 'state')
        if (latest.phase !== 'BOOKED') {
          s.error = '会话或号源已更新，请按最新信息重新选择。'
          if (latest.phase === 'PENDING') s.backStep = 3
        }
        return
      } catch (failure) {
        err = failure
      }
    }
    if (page.session !== s) return
    if (err.status === 401) {
      const needsManualCheck = action === 'confirm' || (s.needsSync && page.data.step === 4)
      Object.assign(s, newSession(), { needsManualCheck })
      s.error = needsManualCheck
        ? '会话已过期，挂号可能已成功。请先联系维护者核对挂号结果，避免重复挂号。'
        : '会话已过期，请重新开始导诊。'
    } else if (action === 'confirm' || action === 'state' || s.needsSync) {
      s.needsSync = true
      s.error = '暂时无法确认最新状态，请先核对，避免重复提交。'
    } else {
      s.error = messageFor(err)
      if (action === 'messages') {
        s.retryText = fields.text
        if (!s.draft) s.draft = fields.text
      }
    }
  } finally {
    if (page.session === s) {
      s.pending = ''
      s.task = null
      update(page, scroll)
    }
  }
}

function respond(page, value) {
  const s = page.session
  if (page.data.locked || page.data.phase !== 'ASKING') return
  const text = value.trim()
  if (!text) s.error = '请先输入模拟症状，或选择下方快捷回复。'
  else if (text.length > 200) s.error = '请将模拟回答控制在 200 字以内。'
  else if (/@|(?:\d[\s-]*){7}|身份证|手机号|我叫|姓名|住址|电话/.test(text.normalize('NFKC'))) {
    s.error = '请移除联系方式和身份信息，只描述模拟症状。'
  } else {
    s.retryText = ''
    return run(page, 'messages', { text })
  }
  update(page, 'top')
}

Page({
  data: startView(),

  onLoad() {
    this.session = newSession()
    return this.connect()
  },
  onUnload() {
    const s = this.session
    this.session = null
    if (s && s.task) s.task.abort()
  },
  connect() {
    if (!this.data.phase) return run(this, 'sessions')
  },
  restartAfterCheck() {
    if (!this.session || !this.session.needsManualCheck) return
    this.session.needsManualCheck = false
    return this.connect()
  },
  help() {
    wx.showModal({
      title: '如何使用云诊',
      content: '用虚构样例描述症状、持续时间和伴随情况。参考 AI 建议选择科室，再按专长和出诊时段选择医生。核对后手动确认，只生成教学回执。退出前请保存编号。请勿输入真实个人资料。',
      showCancel: false, confirmText: '知道了', confirmColor: '#225fd7',
    })
  },
  restart() {
    const s = this.session
    if (!s || !s.state || this.data.locked) return
    if (s.state.phase === 'BOOKED') return run(this, 'reset')
    wx.showModal({
      title: '重新开始导诊？', content: '将清除本次对话和已选号源。已确认的模拟挂号不受影响。',
      confirmText: '重新开始', cancelText: '取消', confirmColor: '#225fd7',
      success: result => {
        if (result.confirm && this.session === s && !this.data.locked) run(this, 'reset')
      },
    })
  },
  onInput(event) {
    if (this.data.locked || this.data.phase !== 'ASKING') return
    const s = this.session
    s.draft = event.detail.value
    s.error = s.retryText = ''
    this.setData({ input: s.draft, retry: false, error: '' })
  },
  send() { return respond(this, this.session.draft) },
  quick(event) {
    const text = event.currentTarget.dataset.text
    if (this.data.options.includes(text)) return respond(this, text)
  },
  retrySend() {
    if (this.session.retryText) return respond(this, this.session.retryText)
  },
  swap() {
    if (this.data.locked || this.data.phase !== 'ASKING') return
    this.session.alternate = !this.session.alternate
    update(this)
  },

  chooseDepartment(event) {
    const id = Number(event.currentTarget.dataset.id)
    if (this.data.step !== 2 || !this.session.state.departments.some(d => d.id === id)) return
    return run(this, 'departments/select', { departmentId: id })
  },
  refresh() {
    if (this.data.step === 3) return run(this, 'departments/select', { departmentId: this.session.state.department.id })
  },
  choosePeriod(event) {
    const period = event.currentTarget.dataset.period
    if (this.data.locked || this.data.step !== 3 || !this.data.periods.includes(period)) return
    this.session.period = period
    update(this)
  },
  chooseDate(event) {
    const date = event.currentTarget.dataset.date
    if (this.data.locked || this.data.step !== 3 || !this.data.dates.some(d => d.date === date)) return
    this.session.date = date
    update(this)
  },
  chooseSlot(event) {
    const id = Number(event.currentTarget.dataset.id)
    if (this.data.step !== 3 || !this.data.slots.some(slot => slot.id === id)) return
    return run(this, 'slots/select', { slotId: id })
  },
  back() {
    const s = this.session
    if (this.data.locked || this.data.step < 3 || s.state.phase === 'BOOKED') return
    s.backStep = this.data.step - 1
    s.error = ''
    update(this, 'top')
  },

  confirm() {
    const s = this.session
    if (!this.data.canConfirm || !s || s.state.phase !== 'PENDING' || s.backStep) return
    return run(this, 'confirm', { confirmationId: s.state.confirmationId, confirmed: true })
  },
  sync() {
    if (this.data.needsSync) return run(this, 'state')
  },
  copy(event) {
    if (!this.data.receiptNumber || this.data.locked) return
    const number = this.data.receiptNumber
    const full = receiptText(this.data)
    const justNumber = event.currentTarget.dataset.kind === 'number'
    const show = (copyMessage, manualCopy) => {
      if (this.session && number === this.data.receiptNumber) this.setData({ copyMessage, manualCopy })
    }
    wx.setClipboardData({
      data: justNumber ? number : full,
      success: () => show(justNumber ? '已复制教学模拟挂号编号。' : '已复制完整教学模拟回执。', ''),
      fail: () => show('自动复制失败，请长按下方回执手动复制。', full),
    })
  },
})
