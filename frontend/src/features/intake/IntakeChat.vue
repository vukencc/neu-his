<!-- Codex 辅助实现 D2 的问询入口。对话只回显服务端返回的安全摘要。 -->
<script setup lang="ts">
import { computed, nextTick, ref, watch } from 'vue'
import { Top, Refresh } from '@element-plus/icons-vue'
import type { State } from '../../api/triage'

const props = defineProps<{ state: State; locked: boolean; thinking: boolean }>()
const emit = defineEmits<{ send: [text: string] }>()
const text = ref('')
const page = ref(0)
const warning = ref('')
const input = ref<globalThis.HTMLTextAreaElement>()
const choices = [
  [['咳嗽', '喉咙痛', '眼睛痒'], ['皮疹', '牙疼', '扭伤']],
  [['今天', '3天', '1周'], ['2小时', '2天', '1个月']],
  [['没有', '发热', '头痛'], ['鼻塞', '咽痛', '腹痛']],
]
const fields = ['symptom', 'duration', 'extra'] as const
const progress = computed(() => props.state.duration ? 2 : props.state.symptom ? 1 : 0)
const answered = computed(() => fields.filter(field => props.state[field]).length)
const history = ref<{ question: string; summary: string }[]>([])
const placeholders = ['请描述模拟症状，例如“咳嗽”', '输入持续时间，例如“3天”', '输入伴随情况，没有可填“没有”']
watch(() => props.state, async (current, previous) => {
  // 一次回答可同时包含症状、时长和伴随情况，无需补写模型没有问过的问题。
  const updates = fields.filter(key => current[key] && current[key] !== previous?.[key])
  if (updates.length) {
    const summary = updates.map(key => key === 'extra' ? '伴随情况：' + current[key] : current[key]).join(' · ')
    history.value.push({ question: previous?.question ?? '', summary })
  }
  text.value = warning.value = ''
  page.value = 0
  await nextTick()
  if (progress.value > 0) input.value?.scrollIntoView?.({ block: 'nearest' })
}, { immediate: true })
function submit(value: string) {
  if (props.locked || !value.trim()) return
  if (value.length > 200) {
    warning.value = '请将模拟回答控制在 200 字以内。'
    return
  }
  if (/@|(?:\d[\s-]*){7}|身份证|手机号|我叫|姓名|住址|电话/.test(value.normalize('NFKC'))) {
    warning.value = '请移除联系方式和身份信息，只描述模拟症状。'
    return
  }
  warning.value = ''
  emit('send', value.trim())
}
function handleKey(event: globalThis.KeyboardEvent) {
  if (event.key !== 'Enter' || event.shiftKey || event.isComposing) return
  event.preventDefault()
  submit(text.value)
}
</script>

<template>
  <section class="intake" :class="{ conversation: progress > 0 }">
    <template v-if="!progress">
      <img class="mascot" src="/assistant.svg" alt="" />
      <h1>您好，我是<span>云诊助手</span></h1>
      <p class="lead" aria-live="polite">{{ state.question }}</p>
    </template>
    <template v-else>
      <h1>症状问询 <small>已填 {{ answered }} / 3 项</small></h1>
      <div class="history" role="log" aria-label="本次对话">
        <template v-for="(turn, index) in history" :key="index">
          <div v-if="turn.question" class="assistant">
            <img src="/assistant.svg" alt="云诊助手" /><p>{{ turn.question }}</p>
          </div>
          <p class="answer">{{ turn.summary }}</p>
        </template>
        <div class="assistant">
          <img src="/assistant.svg" alt="云诊助手" /><p>{{ state.question }}</p>
        </div>
      </div>
    </template>
    <form class="composer" @submit.prevent="submit(text)">
      <textarea ref="input" v-model="text" maxlength="200" :placeholder="placeholders[progress]" :disabled="locked"
        aria-label="输入模拟问询回答" autocomplete="off" spellcheck="false" @keydown="handleKey" @input="warning = ''" />
      <div class="row">
        <span v-if="thinking" class="loading" role="status">AI 正在整理您的描述<i /></span>
        <span v-else>{{ text.length }} / 200 <span class="key-hint">· 回车发送，Shift + 回车换行</span></span>
        <button class="send" type="submit" :disabled="locked || !text.trim()" aria-label="发送回答"><Top /></button>
      </div>
    </form>
    <p v-if="warning" class="error" role="alert">{{ warning }}</p>
    <div class="shortcuts">
      <div class="row">
        <span>{{ progress ? '快捷回复' : '试试这些模拟症状' }}</span>
        <button :disabled="locked" class="link" @click="page = 1 - page"><Refresh />换一组</button>
      </div>
      <div class="examples">
        <button v-for="option in choices[progress][page]" :key="option" :disabled="locked" @click="submit(option)">
          {{ option }}<svg viewBox="0 0 20 20" fill="none" aria-hidden="true"><path d="M5 15L15 5M5 5H15V15" stroke="currentColor" stroke-width="1.7" stroke-linejoin="round" stroke-linecap="round"/></svg>
        </button>
      </div>
    </div>
  </section>
</template>
