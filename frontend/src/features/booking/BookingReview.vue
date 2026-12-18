<!-- Codex 辅助实现 D5 的预约核对与回执。确认前只显示意向号源，成功后仅显示服务器回执。 -->
<script setup lang="ts">
import { computed, ref } from 'vue'
import { ArrowLeft, CircleCheckFilled, CopyDocument } from '@element-plus/icons-vue'
import type { State } from '../../api/triage'

const props = defineProps<{ state: State; locked: boolean; confirming: boolean }>()
defineEmits<{ back: []; confirm: []; restart: [] }>()
const receipt = computed(() => props.state.phase === 'BOOKED' ? props.state.receipt : null)
const details = computed(() => receipt.value ?? props.state.selected)
const copyMessage = ref('')
async function copy() {
  if (!receipt.value) return
  try {
    await globalThis.navigator.clipboard.writeText(receipt.value.number)
    copyMessage.value = '已复制'
  } catch { copyMessage.value = '请长按编号手动复制' }
}
</script>
<template>
  <section v-if="details" class="selection review">
    <template v-if="receipt">
      <CircleCheckFilled class="checkmark" />
      <h1>模拟挂号成功</h1>
      <p class="lead">请保存下方教学回执。此预约不具备真实就诊效力。</p>
    </template>
    <template v-else>
      <button class="link" :disabled="locked" @click="$emit('back')"><ArrowLeft />重选医生</button>
      <h1>核对挂号信息</h1>
      <p class="lead">请核对以下信息，确认后才会提交模拟挂号。</p>
    </template>
    <div class="ticket">
      <dl>
        <div><dt>就诊科室</dt><dd>{{ receipt?.departmentName ?? state.department?.name }}</dd></div>
        <div><dt>出诊医生</dt><dd>{{ details.doctorName }} <small v-if="!receipt">{{ state.selected?.title }}</small></dd></div>
        <div><dt>就诊日期</dt><dd>{{ details.date }}</dd></div>
        <div><dt>出诊时段</dt><dd>{{ details.period }}</dd></div>
        <div><dt>模拟挂号费</dt><dd>¥{{ details.fee.toFixed(2) }}</dd></div>
      </dl>
      <div class="perforation" />
      <div v-if="receipt" class="number">
        <div class="row"><span>挂号编号</span><button class="link" @click="copy"><CopyDocument />{{ copyMessage || '复制编号' }}</button></div>
        <strong>{{ receipt.number }}</strong>
      </div>
      <div v-else class="row confirm">
        <span>教学模拟，不会实际扣费</span>
        <button type="button" class="primary" :disabled="locked" @click="$emit('confirm')">{{ confirming ? '正在提交…' : '确认模拟挂号' }}</button>
      </div>
    </div>
    <button v-if="receipt" class="primary" :disabled="locked" @click="$emit('restart')">开始新的导诊</button>
  </section>
</template>
