<!-- AI 辅助实现（基于 Codex 初稿完善）D5 的预约核对与回执。确认前只显示意向号源，成功后仅显示经校验的服务端回执。 -->
<script setup lang="ts">
import { computed, nextTick, ref, watch } from 'vue'
import { ArrowLeft, CircleCheckFilled, Clock, CopyDocument, DocumentCopy, WarningFilled } from '@element-plus/icons-vue'
import type { Department, Receipt, Slot, State } from '../../api/triage'

const props = withDefaults(defineProps<{
  state: State
  locked: boolean
  confirming: boolean
  needsSync?: boolean
  syncing?: boolean
  syncError?: string
}>(), {
  needsSync: false,
  syncing: false,
})

const emit = defineEmits<{ back: []; confirm: []; sync: []; restart: [] }>()

function isValidDateString(value: string) {
  if (!/^\d{4}-\d{2}-\d{2}$/.test(value)) return false
  const [year, month, day] = value.split('-').map(Number)
  const date = new Date(Date.UTC(year, month - 1, day))
  return date.getUTCFullYear() === year && date.getUTCMonth() === month - 1 && date.getUTCDate() === day
}

function isValidReceipt(
  candidate: Receipt | null | undefined,
  selected: Slot | null,
  department: Department | null,
  confirmationId: string | null,
): candidate is Receipt {
  if (!candidate) return false
  const number = candidate.number?.trim()
  const departmentName = candidate.departmentName?.trim()
  const doctorName = candidate.doctorName?.trim()
  const period = candidate.period?.trim()
  if (!number || !departmentName || !doctorName || !period) return false
  if (confirmationId && number === confirmationId.trim()) return false
  if (!Number.isSafeInteger(candidate.slotId) || candidate.slotId <= 0) return false
  if (!isValidDateString(candidate.date)) return false
  if (!Number.isFinite(candidate.fee) || candidate.fee < 0) return false
  if (selected) {
    if (
      candidate.slotId !== selected.id
      || candidate.doctorName !== selected.doctorName
      || candidate.date !== selected.date
      || candidate.period !== selected.period
      || candidate.fee !== selected.fee
    ) {
      return false
    }
  }
  if (department && candidate.departmentName !== department.name) return false
  return true
}

const receipt = computed<Receipt | null>(() => {
  if (props.state.phase !== 'BOOKED') return null
  return isValidReceipt(
    props.state.receipt,
    props.state.selected,
    props.state.department,
    props.state.confirmationId,
  )
    ? props.state.receipt
    : null
})

const hasInvalidBookedReceipt = computed(() => props.state.phase === 'BOOKED' && !receipt.value)
const details = computed(() => receipt.value ?? props.state.selected)
const departmentName = computed(() => receipt.value?.departmentName ?? props.state.department?.name ?? '')

const submitting = ref(false)
watch(
  [
    () => props.confirming,
    () => props.needsSync,
    () => props.locked,
    () => props.state.phase,
    () => props.state.revision,
    () => props.state.confirmationId,
  ],
  ([confirming, needsSync, locked]) => {
    if (!confirming && (!locked || needsSync)) {
      submitting.value = false
    }
  },
)

const isConfirming = computed(() => !receipt.value && (props.confirming || submitting.value))
const isAwaitingSync = computed(() => !isConfirming.value && !receipt.value && (props.needsSync || hasInvalidBookedReceipt.value))
const canConfirm = computed(() =>
  !receipt.value
  && props.state.phase === 'PENDING'
  && !!props.state.selected
  && !!props.state.confirmationId
  && !props.locked
  && !props.confirming
  && !props.needsSync
  && !submitting.value,
)
const canGoBack = computed(() =>
  props.state.phase === 'PENDING'
  && !props.locked
  && !props.confirming
  && !props.needsSync
  && !submitting.value,
)

const statusBadge = computed(() => {
  if (receipt.value) return { label: '已完成', kind: 'done' as const }
  if (isConfirming.value) return { label: '提交中', kind: 'submitting' as const }
  if (hasInvalidBookedReceipt.value) return { label: '回执异常', kind: 'sync' as const }
  if (isAwaitingSync.value) return { label: '待核验', kind: 'sync' as const }
  return { label: '待确认', kind: 'pending' as const }
})

const receiptText = computed(() => {
  if (!receipt.value) return ''
  return [
    '云诊 AI 导诊 · 教学模拟挂号回执（仅供教学模拟，不具备真实就诊效力）',
    `挂号编号：${receipt.value.number}`,
    `就诊科室：${receipt.value.departmentName}`,
    `出诊医生：${receipt.value.doctorName}`,
    `就诊日期：${receipt.value.date}`,
    `出诊时段：${receipt.value.period}`,
    `模拟挂号费：¥${receipt.value.fee.toFixed(2)}`,
  ].join('\n')
})

const copyState = ref<'idle' | 'copied-receipt' | 'copied-number' | 'failed'>('idle')
const copyMessage = ref('')
const manualCopyInput = ref<globalThis.HTMLTextAreaElement>()

watch(() => receipt.value?.number, () => {
  copyState.value = 'idle'
  copyMessage.value = ''
})

function selectManualText() {
  const field = manualCopyInput.value
  if (!field) return
  field.focus()
  field.select()
  try {
    field.setSelectionRange(0, field.value.length)
  } catch {
    // 部分只读或测试环境中忽略选区接口限制
  }
}

async function copyText(target: 'receipt' | 'number') {
  if (!receipt.value) return
  const text = target === 'receipt' ? receiptText.value : receipt.value.number
  try {
    const clipboard = globalThis.navigator?.clipboard
    if (!clipboard?.writeText) throw new Error('clipboard unavailable')
    await clipboard.writeText(text)
    copyState.value = target === 'receipt' ? 'copied-receipt' : 'copied-number'
    copyMessage.value = target === 'receipt'
      ? '已复制完整教学模拟回执。'
      : '已复制教学模拟挂号编号。'
  } catch {
    copyState.value = 'failed'
    copyMessage.value = '自动复制失败，请手动复制下方回执。'
    await nextTick()
    selectManualText()
  }
}

function requestConfirm() {
  if (!canConfirm.value) return
  submitting.value = true
  emit('confirm')
}

function requestBack() {
  if (!canGoBack.value) return
  emit('back')
}
</script>
<template>
  <section v-if="details || hasInvalidBookedReceipt" class="selection review">
    <template v-if="receipt">
      <div class="status-head step-heading">
        <CircleCheckFilled class="checkmark" />
        <span :class="['status-pill', `is-${statusBadge.kind}`]">{{ statusBadge.label }}</span>
      </div>
      <h1>模拟挂号成功</h1>
      <p class="lead">请保存下方回执。本次挂号仅供教学模拟，不具备真实就诊效力。</p>
    </template>
    <template v-else>
      <div class="review-nav step-heading">
        <button type="button" class="link" :disabled="!canGoBack" @click="requestBack"><ArrowLeft />重选医生</button>
        <span :class="['status-pill', `is-${statusBadge.kind}`]">{{ statusBadge.label }}</span>
      </div>
      <h1>核对挂号信息</h1>
      <p v-if="!isConfirming && !isAwaitingSync" class="lead">当前尚未扣号。请核对以下信息，确认无误后再提交。</p>
    </template>

    <div v-if="isConfirming" class="status-banner is-submitting" role="status" aria-live="polite">
      <Clock />
      <div>
        <strong>正在提交模拟挂号</strong>
        <p>请稍候，暂时不要刷新页面。</p>
      </div>
    </div>
    <div v-else-if="isAwaitingSync" class="status-banner is-sync" role="alert">
      <WarningFilled />
      <div>
        <strong>{{ hasInvalidBookedReceipt ? '未获取到有效挂号回执' : '挂号结果待核验' }}</strong>
        <p>{{ syncError || '请先核对挂号结果，避免重复提交。' }}</p>
        <button
          type="button"
          class="primary sync-action"
          :disabled="syncing"
          :aria-busy="syncing || undefined"
          @click="$emit('sync')"
        >
          {{ syncing ? '正在核对…' : '核对最新状态' }}
        </button>
      </div>
    </div>

    <div v-if="details" class="ticket">
      <dl>
        <div><dt>就诊科室</dt><dd>{{ departmentName }}</dd></div>
        <div><dt>出诊医生</dt><dd>{{ details.doctorName }} <small v-if="!receipt && state.selected?.title">{{ state.selected.title }}</small></dd></div>
        <div><dt>就诊日期</dt><dd>{{ details.date }}</dd></div>
        <div><dt>出诊时段</dt><dd>{{ details.period }}</dd></div>
        <div><dt>模拟挂号费</dt><dd>¥{{ details.fee.toFixed(2) }}</dd></div>
      </dl>
      <div class="perforation" />
      <div v-if="receipt" class="number">
        <div class="row number-head">
          <span>教学模拟挂号编号</span>
          <div class="copy-actions">
            <button type="button" class="link" @click="copyText('number')">
              <CopyDocument />{{ copyState === 'copied-number' ? '已复制编号' : '复制编号' }}
            </button>
            <button type="button" class="secondary copy-full" @click="copyText('receipt')">
              <DocumentCopy />{{ copyState === 'copied-receipt' ? '已复制回执' : '复制完整回执' }}
            </button>
          </div>
        </div>
        <strong class="receipt-code">{{ receipt.number }}</strong>
        <p class="receipt-note">回执仅含挂号编号和预约信息，不含问询内容。</p>
        <p
          v-if="copyMessage"
          role="status"
          aria-live="polite"
          :class="['copy-feedback', copyState === 'failed' ? 'is-error' : 'is-success']"
        >
          {{ copyMessage }}
        </p>
        <div v-if="copyState === 'failed'" class="manual-copy">
          <div class="row manual-copy-head">
            <label for="manual-receipt-text">手动选取教学模拟回执</label>
            <button type="button" class="link" @click="selectManualText">全选回执文本</button>
          </div>
          <textarea
            id="manual-receipt-text"
            ref="manualCopyInput"
            readonly
            rows="7"
            aria-label="可手动选取的教学模拟回执"
            :value="receiptText"
            @focus="selectManualText"
          />
        </div>
      </div>
      <div v-else-if="state.phase === 'PENDING'" class="row confirm">
        <span>教学模拟，不会实际扣费</span>
        <button
          type="button"
          class="primary"
          :disabled="!canConfirm"
          :aria-busy="isConfirming || undefined"
          @click="requestConfirm"
        >
          {{ isConfirming ? '正在提交…' : '确认模拟挂号' }}
        </button>
      </div>
    </div>
    <button v-if="receipt" type="button" class="primary" :disabled="locked" @click="$emit('restart')">开始新的导诊</button>
  </section>
</template>
<style scoped>
.status-head {
  justify-content: flex-start;
}
.sync-action {
  margin-top: 12px;
}
.number-head {
  flex-wrap: wrap;
  align-items: center;
}
.copy-actions {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 10px;
}
.copy-full {
  padding: 0 14px;
  font-size: 14px;
}
.receipt-code {
  user-select: all;
}
.receipt-note {
  margin-top: 10px;
  font-size: 13px;
  color: var(--muted);
}
.copy-feedback {
  margin-top: 10px;
  font-size: 13px;
  line-height: 1.6;
}
.copy-feedback.is-success {
  color: #057569;
}
.copy-feedback.is-error {
  color: #973715;
}
.manual-copy {
  margin-top: 12px;
  padding: 12px;
  border-radius: 12px;
  background: #f7faff;
  border: 1px solid var(--line);
}
.manual-copy-head {
  margin-bottom: 8px;
  font-size: 13px;
  color: #294669;
  font-weight: 600;
}
.manual-copy textarea {
  display: block;
  width: 100%;
  padding: 10px 12px;
  border-radius: 10px;
  border: 1px solid #c9dbf5;
  background: #ffffff;
  color: #172b4e;
  font-size: 13px;
  line-height: 1.65;
  resize: vertical;
  font-family: ui-monospace, SFMono-Regular, Menlo, Consolas, monospace;
}
@media (max-width: 640px) {
  .number-head {
    flex-direction: column;
    align-items: flex-start;
  }
  .copy-actions {
    width: 100%;
    justify-content: space-between;
  }
  .manual-copy-head {
    flex-wrap: wrap;
  }
}
</style>
