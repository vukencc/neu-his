<!-- Codex 辅助实现 D3 的科室选择入口。推荐与可选项均来自同一次导诊。 -->
<script setup lang="ts">
import { ArrowRight, OfficeBuilding } from '@element-plus/icons-vue'
import type { State } from '../../api/triage'
defineProps<{ state: State; locked: boolean }>()
defineEmits<{ choose: [id: number] }>()
</script>
<template>
  <section class="selection">
    <h1>选择就诊科室</h1>
    <p class="lead">{{ state.symptom }} · {{ state.duration }} · 伴随情况：{{ state.extra }}</p>
    <div v-if="state.recommended" class="recommended">
      <div class="row">
        <div><p class="eyebrow"><OfficeBuilding /> AI 推荐科室</p><h2>{{ state.recommended.name }}</h2></div>
        <button class="primary" :disabled="locked" @click="$emit('choose', state.recommended.id)">查看出诊医生 <ArrowRight /></button>
      </div>
      <p>{{ state.phase === 'RECOMMENDED' ? state.question : '您可以重新选择本次模拟就诊的科室。' }}</p>
    </div>
    <h3>其他科室</h3>
    <div class="alternatives">
      <button v-for="dept in state.departments.filter(d => d.id !== state.recommended?.id)" :key="dept.id"
        :disabled="locked" @click="$emit('choose', dept.id)">{{ dept.name }}<ArrowRight /></button>
    </div>
  </section>
</template>
