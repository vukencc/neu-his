<!-- Codex 辅助提取。问询和选科共用同一份只读摘要，不显示输入草稿。 -->
<script setup lang="ts">
import { computed } from 'vue'
import type { State } from '../api/triage'

const props = defineProps<{ state: Pick<State, 'symptom' | 'duration' | 'extra'> }>()
const fields = [
  { key: 'symptom', label: '主诉' },
  { key: 'duration', label: '持续时长' },
  { key: 'extra', label: '伴随情况' },
] as const
const items = computed(() => fields.map(({ key, label }) => ({
  key, label, value: props.state[key].trim(),
})))
const missing = computed(() => items.value.filter(item => !item.value).map(item => item.label))
</script>

<template>
  <section class="intake-summary surface" aria-labelledby="intake-summary-title">
    <div class="row">
      <h2 id="intake-summary-title">本次问询摘要</h2>
      <span v-if="!missing.length" class="status-pill is-done summary-count done">三项齐全</span>
    </div>
    <dl class="summary-list">
      <div v-for="item in items" :key="item.key" class="summary-item" :class="{ pending: !item.value }" :data-field="item.key">
        <dt>{{ item.label }}</dt>
        <dd>{{ item.value || '待补' }}</dd>
      </div>
    </dl>
    <p v-if="missing.length" class="summary-hint">还需补充{{ missing.join('、') }}</p>
  </section>
</template>

<style scoped>
.intake-summary { margin-top: var(--section-gap); padding: 16px 18px; text-align: left }
.intake-summary h2 { font-size: 15px; line-height: 1.5; color: #24416a }
.summary-list { display: grid; grid-template-columns: repeat(3, minmax(0, 1fr)); gap: 10px; margin-top: 12px }
.summary-item {
  min-width: 0; padding: 10px 12px; border: 1px solid #e1ebf8;
  border-radius: 12px; background: #f8fbff;
}
.summary-item dt { color: var(--muted); font-size: 12px; line-height: 1.5 }
.summary-item dd {
  margin-top: 2px; color: #1d385c; font-size: 15px; font-weight: 600;
  line-height: 1.55; overflow-wrap: anywhere;
}
.summary-item.pending { border-style: dashed; border-color: #e5be93; background: #fffaf3 }
.summary-item.pending dd { color: #a45f20; font-weight: 550 }
.summary-hint { margin-top: 10px; font-size: 13px; line-height: 1.6; color: #5a7191 }
@media (max-width: 640px) {
  .intake-summary { padding: 13px 14px }
  .summary-list { grid-template-columns: 1fr; gap: 6px }
  .summary-item { display: flex; align-items: baseline; justify-content: space-between; gap: 12px; padding: 8px 11px }
  .summary-item dt { flex-shrink: 0 }
  .summary-item dd { margin-top: 0; font-size: 14px; text-align: right }
}
</style>
