<script setup lang="ts">
import { computed, onBeforeUnmount, ref } from 'vue'
import { Check, Clock3, FileCode2, ListChecks, Sparkles, Terminal } from '@lucide/vue'
import type { HistoryRow } from '../types'

const props = defineProps<{ entry: HistoryRow }>()
const steps = [
  { key:'PENDING', title:'等待处理', text:'代码已收到，正在等待空闲的评测环境。', icon:FileCode2 },
  { key:'COMPILING', title:'编译代码', text:'正在检查 C++17 源码并生成可执行文件。', icon:Terminal },
  { key:'RUNNING', title:'运行测试', text:'正在依次运行普通用例和边界用例，核对程序输出。', icon:ListChecks },
  { key:'EVALUATING', title:'生成评测报告', text:'正在结合源码与执行结果分析问题，整理分项得分和修改建议。', icon:Sparkles },
]
const stars = [[26,89], [112,44], [202,71], [294,19]]
const current = computed(() => steps.findIndex(step => step.key === props.entry.status))
const skip = computed(() => props.entry.verdict === 'CE')
const start = Date.now()
const seconds = ref(0)
const timer = setInterval(() => { seconds.value = Math.floor((Date.now() - start) / 1000) },1000)
onBeforeUnmount(() => clearInterval(timer))
</script>

<template>
  <section class="panel processing" data-testid="processing">
    <div class="visual" aria-hidden="true">
      <svg viewBox="0 0 320 112">
        <polyline :points="stars.join(' ')" fill="none" stroke="#c1e6ff" stroke-dasharray="4 5"/>
        <g v-for="([x,y],index) in stars" :key="index" :transform="'translate('+x+' '+y+')'">
          <circle v-if="current===index" r="13" class="beacon" stroke="#ffcf72" fill="none"/>
          <path v-if="skip && index===2" d="M-4 -4 4 4M-4 4 4 -4" stroke="white" stroke-width="2"/>
          <path v-else d="M0 -11Q1 -1 10 0Q1 1 0 11Q-1 1 -10 0Q-1 -1 0 -11" :class="{ lit:index<=current }"/>
        </g>
      </svg>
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
          :class="{done: index < current && !(skip && index===2), active: index === current}">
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
.visual { background:#09233e url(/scenes/valley-night.webp) 11% 56% / cover; position:relative; overflow:hidden }
.visual svg { width:70%; height:32%; position:absolute; top:4%; left:15%; fill:#fff; filter:drop-shadow(0 1px 2px #052239) }
.lit { fill:#ffca61; filter:drop-shadow(0 0 5px #ffaa13); animation:enter .35s var(--ease) }
.beacon { animation:signal 1.8s ease-out infinite }
@keyframes signal { from { transform:scale(.5) } to { transform:scale(1.85); opacity:0 } }
.steps { padding:clamp(26px,4vw,65px) }
h1 { margin:20px 0 6px }
p { color:var(--muted); min-height:3.3em }
ol { margin:20px 0; padding:0; list-style:none }
li { display:flex; gap:15px; align-items:center; color:var(--muted); padding:9px 0; font-weight:600 }
li span { transition:background .45s,color .45s,box-shadow .45s; width:34px; height:34px; display:grid; place-items:center; border-radius:50%; background:var(--paper) }
li small { margin-left:auto }
.done span { background:var(--tint); color:var(--blue) }
.active span { color:var(--surface); background:var(--blue); box-shadow:0 0 0 5px var(--tint) }
.active,.active small { color:var(--blue) }
@media(max-width:700px) {
  .processing { grid-template-columns:minmax(0,1fr) }
  .visual { height:190px; background-position:20% 54% }
  .visual svg { left:36%; width:60%; top:1% }
  .steps { padding:22px }
  h1 { margin-top:12px }
  ol { margin:10px 0 }
}
</style>
