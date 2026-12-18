<!-- Codex 辅助实现 D4 的排班入口。按可选日期分组，保留接口的匹配顺序。 -->
<script setup lang="ts">
import { computed, ref } from 'vue'
import { ArrowLeft, Refresh, UserFilled } from '@element-plus/icons-vue'
import type { State } from '../../api/triage'

const props = defineProps<{ state: State; locked: boolean }>()
defineEmits<{ back: []; refresh: []; choose: [id: number] }>()
const dates = computed(() => [...new Set(props.state.slots.map(slot => slot.date))].sort())
const chosen = ref(props.state.selected?.date)
const current = computed(() => chosen.value && dates.value.includes(chosen.value) ? chosen.value : dates.value[0])
const options = computed(() => props.state.slots.filter(slot => slot.date === current.value))
const weekday = new Intl.DateTimeFormat('zh-CN', { weekday: 'short', timeZone: 'Asia/Shanghai' })
</script>
<template>
  <section class="selection">
    <div class="row">
      <button class="link" :disabled="locked" @click="$emit('back')"><ArrowLeft />重新选科</button>
      <button class="link" :disabled="locked" @click="$emit('refresh')"><Refresh />刷新号源</button>
    </div>
    <h1>{{ state.department?.name }} · 选择医生</h1>
    <p class="lead">{{ state.phase === 'CHOOSING' ? state.question : '请重新选择医生及出诊时段。' }}</p>
    <div v-if="dates.length" class="schedule">
      <div class="dates" role="group" aria-label="出诊日期">
        <button v-for="date in dates" :key="date" :aria-pressed="current === date"
          :disabled="locked" @click="chosen = date">
          {{ date.slice(5).replace('-', '/') }}
          <span>{{ weekday.format(new Date(date + 'T12:00:00+08:00')) }}</span>
        </button>
      </div>
      <ul>
        <li v-for="slot in options" :key="slot.id" class="doctor">
          <span class="portrait"><UserFilled /></span>
          <div class="person">
            <strong>{{ slot.doctorName }}</strong> <small>{{ slot.title }}</small>
            <p>擅长 {{ slot.specialty }}</p>
          </div>
          <div class="shift">
            <strong>{{ slot.period }}</strong>
            <p>¥{{ slot.fee.toFixed(2) }}<small>{{ slot.remaining > 0 ? '余 ' + slot.remaining + ' 号' : '已约满' }}</small></p>
          </div>
          <button class="secondary" :disabled="locked || slot.remaining < 1"
            :aria-label="'选择' + slot.doctorName + ' ' + slot.period" @click="$emit('choose', slot.id)">选择</button>
        </li>
      </ul>
    </div>
    <p v-else class="empty">近期暂无可用号源。请稍后刷新，或重新选择科室。</p>
  </section>
</template>
