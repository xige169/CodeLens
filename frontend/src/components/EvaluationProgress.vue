<script setup lang="ts">
import { computed, onBeforeUnmount, ref } from 'vue'
import { Check, Clock3, FileCode2, ListChecks, Sparkles, Terminal } from '@lucide/vue'
import type { HistoryRow } from '../types'
import FlowLines from './FlowLines.vue'

const props = defineProps<{ entry: HistoryRow }>()
const steps = [
  { key:'PENDING', title:'等待处理', text:'代码已收到，正在等待空闲的评测环境。', icon:FileCode2 },
  { key:'COMPILING', title:'编译代码', text:'正在检查 C++17 源码并生成可执行文件。', icon:Terminal },
  { key:'RUNNING', title:'运行测试', text:'正在依次运行普通用例和边界用例，核对程序输出。', icon:ListChecks },
  { key:'EVALUATING', title:'生成评测报告', text:'正在结合源码与执行结果分析问题，整理分项得分和修改建议。', icon:Sparkles },
]
const current = computed(() => steps.findIndex(step => step.key === props.entry.status))
const skip = computed(() => props.entry.verdict === 'CE')
const start = Date.now()
const seconds = ref(0)
const timer = setInterval(() => { seconds.value = Math.floor((Date.now() - start) / 1000) },1000)
onBeforeUnmount(() => clearInterval(timer))
</script>

<template>
  <section class="panel processing" data-testid="processing">
    <div class="visual">
      <FlowLines />
      <div class="orbit" aria-hidden="true">
        <i/><i/><i/>
        <div class="scan"></div>
        <div class="core"><component :is="steps[current]?.icon || FileCode2" :size="39" /></div>
      </div>
    </div>
    <div class="steps">
      <div class="between">
        <span class="badge blue">评测进行中</span>
        <small class="row"><Clock3 :size="15"/>已等待 {{ seconds }} 秒</small>
      </div>
      <h1>{{ entry.problemTitle }}</h1>
      <div aria-live="polite">
        <p v-if="skip">编译未通过，已跳过测试，正在生成错误诊断和修改建议。</p>
        <p v-else-if="entry.judgeMode === 'MOCK' && current < 3">正在匹配预置源码和模拟执行结果。</p>
        <p v-else>{{ steps[current]?.text }}</p>
      </div>
      <ol>
        <li v-for="(step,index) in steps" :key="step.key" :aria-current="index === current ? 'step' : undefined"
          :class="{done: index < current, active: index === current}">
          <span><Check v-if="index < current && !(skip && index === 2)" :size="18"/><component :is="step.icon" v-else :size="17"/></span>
          {{ step.title }}
          <small>{{ skip && index === 2 ? '已跳过' : index < current ? '已结束' : index === current ? '进行中' : '待处理' }}</small>
        </li>
      </ol>
      <small>可以离开此页，稍后从「评测历史」查看结果。</small>
    </div>
  </section>
</template>
<style scoped>
.processing { display:grid; grid-template-columns:45% minmax(0,1fr); overflow:hidden; min-height:485px; animation:enter .32s both }
.visual { display:grid; place-items:center; background:radial-gradient(circle,#216963,#103642 62%,#112837); position:relative; overflow:hidden }
.flow { width:170%; left:-30%; color:#78f5eb24 }
.orbit { position:relative; width:min(74%,350px); aspect-ratio:1; display:grid; place-items:center; color:#9bffe1 }
.orbit i,.scan { position:absolute; inset:0; border:1px solid #9cf7df55; border-radius:50% }
.orbit i:nth-child(2) { inset:12% }
.orbit i:nth-child(3) { inset:24% }
.scan { background:conic-gradient(transparent 70%,#48f3bf47 99%,#8ffddd); animation:spin 3.6s linear infinite }
.orbit i:before { content:""; position:absolute; width:8px; height:8px; border-radius:50%; background:#93f7da; left:50%; top:-4px; box-shadow:0 0 14px #5efac8 }
.orbit i { animation:spin 11s linear infinite }
.orbit i:nth-child(2) { animation:spin 8s linear infinite reverse }
.orbit i:nth-child(3) { animation-duration:5s }
.core { position:relative; background:#165253; border-radius:28%; padding:8%; box-shadow:0 0 40px #69ffc949,inset 0 0 0 1px #7ef5c480; display:grid; animation:pulse 2s ease-in-out infinite }
@keyframes spin { to { transform:rotate(360deg) } }
@keyframes pulse { 50% { transform:scale(1.06) } }
.steps { padding:clamp(26px,4vw,65px) }
h1 { margin:20px 0 6px }
p { color:var(--muted); min-height:3.3em }
ol { margin:20px 0; padding:0; list-style:none }
li { display:flex; gap:15px; align-items:center; color:var(--muted); padding:9px 0; font-weight:600 }
li span { width:34px; height:34px; display:grid; place-items:center; border-radius:50%; background:var(--paper) }
li small { margin-left:auto }
.done span { background:var(--tint); color:var(--blue) }
.active span { color:var(--surface); background:var(--blue); box-shadow:0 0 0 5px var(--tint) }
.active,.active small { color:var(--blue) }
@media(max-width:700px) {
  .processing { grid-template-columns:minmax(0,1fr) }
  .visual { height:180px }
  .orbit { width:155px }
  .core svg { width:25px; height:25px }
  .steps { padding:22px }
  h1 { margin-top:12px }
  ol { margin:10px 0 }
}
</style>
