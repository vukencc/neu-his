<!-- Codex 辅助实现。四步导诊共用服务端状态，只有最终核对页能提交挂号。 -->
<script setup lang="ts">
import { computed, ref } from 'vue'
import { Check, Close, Lock, QuestionFilled, RefreshLeft, WarningFilled } from '@element-plus/icons-vue'
import { useTriage } from './api/triage'
import IntakeChat from './features/intake/IntakeChat.vue'
import DepartmentChoice from './features/department/DepartmentChoice.vue'
import DoctorSchedule from './features/doctors/DoctorSchedule.vue'
import BookingReview from './features/booking/BookingReview.vue'

const steps = ['描述症状', '选择科室', '选择医生', '确认挂号']
const { state, step, pending, error, needsSync, needsManualCheck, restartAfterCheck, run, confirmBooking, back } = useTriage()
const locked = computed(() => !!pending.value || needsSync.value)
const reviewSync = computed(() => step.value === 4 && needsSync.value)
const dialog = ref<globalThis.HTMLDialogElement>()
const restarting = ref(false)
const tips = [
  '用虚构样例描述症状、持续时间与伴随情况。请勿填写任何真实个人资料。',
  '查看 AI 推荐，或自行选择本次模拟就诊的科室。',
  '按医生专长与出诊时间选择可用号源。',
  '核对信息后手动确认。此操作只生成教学回执，不占用真实医院号源。',
]
function showInfo(reset: boolean) {
  restarting.value = reset
  dialog.value?.showModal()
}
function restart() {
  if (dialog.value?.open) dialog.value.close()
  run('reset')
}
</script>

<template>
  <div class="shell">
    <header class="topbar">
      <div class="brand"><img src="/yun.svg" alt="" width="38" height="38" />云诊<span>AI 导诊</span></div>
      <ol aria-label="导诊流程" class="steps">
        <li v-for="(item, index) in steps" :key="item"
          :class="{ current: step === index + 1, done: step > index + 1 || state?.phase === 'BOOKED' }"
          :aria-current="step === index + 1 ? 'step' : undefined">
          <span><Check v-if="step > index + 1 || state?.phase === 'BOOKED'" /><template v-else>{{ index + 1 }}</template></span>
          {{ item }}
        </li>
      </ol>
      <div class="top-tools">
        <button v-if="state && (state.symptom || state.phase !== 'ASKING') && state.phase !== 'BOOKED'"
          class="link" :disabled="locked" @click="showInfo(true)"><RefreshLeft />重新导诊</button>
        <button class="link" aria-label="使用说明" @click="showInfo(false)"><QuestionFilled /><span>使用说明</span></button>
      </div>
    </header>

    <main :class="{ 'intake-main': step === 1 && state?.phase !== 'URGENT', 'review-main': step === 4 }" :aria-busy="!!pending">
      <section v-if="needsManualCheck" class="urgent">
        <WarningFilled />
        <h1>挂号结果待核验</h1>
        <p role="alert">会话已过期或中断，挂号可能已成功。请先联系维护者核对挂号结果，避免重复挂号。</p>
        <button class="secondary" @click="restartAfterCheck">已核对结果，重新导诊</button>
      </section>
      <template v-else-if="!state">
        <div class="starting">
          <img class="mascot" src="/assistant.svg" alt="" />
          <h1>您好，我是<span>云诊助手</span></h1>
          <p v-if="pending" class="loading" role="status">正在连接 AI 导诊助手<i /></p>
          <template v-else>
            <p role="alert">{{ error }}</p>
            <button class="primary" @click="run('sessions')"><RefreshLeft />重新连接</button>
          </template>
        </div>
      </template>
      <section v-else-if="state.phase === 'URGENT'" class="urgent">
        <WarningFilled />
        <h1>请优先处理紧急情况</h1>
        <p>{{ state.question }}</p>
        <p v-if="error" role="alert" class="error">{{ error }}</p>
        <button class="secondary" :disabled="!!pending" @click="restart">结束本次导诊</button>
      </section>
      <template v-else>
        <div v-if="error && !reviewSync" role="alert" class="error">
          <WarningFilled />{{ error }}
          <button v-if="needsSync" class="link" :disabled="!!pending" @click="run('state')">核对最新状态</button>
        </div>
        <IntakeChat v-if="step === 1" :state="state" :locked="locked" :thinking="pending === 'messages'" @send="run('messages', { text: $event })" />
        <DepartmentChoice v-else-if="step === 2" :needs-sync="needsSync" :state="state" :locked="locked" @choose="run('departments/select', { departmentId: $event })" />
        <DoctorSchedule v-else-if="step === 3 && state.department" :needs-sync="needsSync" :state="state" :locked="locked"
          @back="back(2)" @refresh="run('departments/select', { departmentId: state.department.id })"
          @choose="run('slots/select', { slotId: $event })" />
        <BookingReview v-else-if="step === 4" :state="state" :locked="locked" :confirming="pending === 'confirm'"
          :needs-sync="needsSync" :syncing="pending === 'state'" :sync-error="reviewSync ? error : ''"
          @sync="run('state')" @back="back(3)" @confirm="confirmBooking" @restart="restart" />
        <p v-if="pending === 'reset' || (pending === 'state' && step !== 4)" class="loading" role="status">正在更新<i /></p>
      </template>
    </main>

    <footer><Lock />仅供教学模拟，请勿输入真实姓名、证件号、电话或病历。</footer>
    <dialog ref="dialog" aria-labelledby="dialog-title">
      <div class="row"><h2 id="dialog-title">{{ restarting ? '重新开始导诊？' : '如何使用云诊' }}</h2>
        <button class="link" aria-label="关闭" @click="dialog?.close()"><Close /></button>
      </div>
      <template v-if="restarting">
        <p>将清除本次对话和已选号源。已确认的模拟挂号不受影响。</p>
        <div class="actions">
          <button class="secondary" @click="dialog?.close()">继续当前导诊</button>
          <button class="primary" :disabled="locked" @click="restart">确认重新开始</button>
        </div>
      </template>
      <template v-else>
        <ol><li v-for="(text, index) in tips" :key="text"><strong>{{ index + 1 }} · {{ steps[index] }}</strong><p>{{ text }}</p></li></ol>
        <p>仅用于模拟，不能代替医生诊断。刷新或关闭页面后无法恢复本次会话，请在离开前留存回执编号。</p>
      </template>
    </dialog>
  </div>
</template>
