// Codex 辅助实现。与 Web 端使用相同的接口字段，确认结果只接受经过核对的预约回执。
const steps = { ASKING: 1, RECOMMENDED: 2, CHOOSING: 3, PENDING: 4, BOOKED: 4, URGENT: 1 }
const validId = id => Number.isSafeInteger(id) && id > 0
const hasText = text => typeof text === 'string' && !!text.trim()
const isDept = dept => dept && validId(dept.id) && hasText(dept.name)

function validSlot(slot, departmentId) {
  if (!slot || !validId(slot.id) || slot.departmentId !== departmentId ||
      !hasText(slot.doctorName) || !hasText(slot.period) ||
      !Number.isFinite(slot.fee) || slot.fee < 0 || !Number.isSafeInteger(slot.remaining) ||
      !/^\d{4}-\d{2}-\d{2}$/.test(slot.date)) return false
  const date = new Date(slot.date + 'T00:00:00Z')
  return Number.isFinite(date.getTime()) && date.toISOString().slice(0, 10) === slot.date
}

function matchesReceipt(receipt, selected, department, confirmationId) {
  return receipt && hasText(receipt.number) && receipt.number.trim() !== confirmationId.trim()
    && receipt.slotId === selected.id && receipt.departmentName === department.name
    && ['doctorName', 'date', 'period', 'fee'].every(key => receipt[key] === selected[key])
}

function validate(state, previous) {
  const invalid = () => { throw new Error('INVALID_STATE') }
  if (!state || !Object.prototype.hasOwnProperty.call(steps, state.phase)
      || !Number.isSafeInteger(state.revision) || state.revision < 0
      || (previous && state.revision < previous.revision)
      || !['question', 'symptom', 'duration', 'extra'].every(key => typeof state[key] === 'string')
      || !Array.isArray(state.departments) || !state.departments.every(isDept)
      || !Array.isArray(state.slots)) invalid()
  if (steps[state.phase] >= 3) {
    const { department, selected, confirmationId, receipt } = state
    if (!isDept(department) || !state.departments.some(d => d.id === department.id && d.name === department.name)
        || !state.slots.every(slot => validSlot(slot, department.id))) invalid()
    if (state.phase === 'PENDING' || state.phase === 'BOOKED') {
      if (!hasText(confirmationId) || !validSlot(selected, department.id) || selected.remaining <= 0) invalid()
      if (state.phase === 'BOOKED') {
        if (!matchesReceipt(receipt, selected, department, confirmationId)) invalid()
        // 对照点击确认前的快照，防止新返回的号源和回执同时串到其他预约。
        if (!previous || previous.phase !== 'PENDING' || previous.confirmationId !== confirmationId
            || !matchesReceipt(receipt, previous.selected, previous.department, previous.confirmationId)) invalid()
      }
    }
  }
  return state
}

module.exports = { steps, validate }
