<script setup lang="ts">
import { computed, onMounted, onBeforeUnmount, ref, watch } from 'vue'
import { ArrowRight, ArrowUpRight, Clock3, Cpu, History, Trophy, X } from '@lucide/vue'
import { request, useLoad } from '../api'
import { dateTime, difficulties, simulated, statuses, verdicts } from '../format'
import { resume } from '../practice'
import type { Exercise, HistoryRow, Page } from '../types'
import LoadState from './LoadState.vue'
import TopicIcon from './TopicIcon.vue'
import VerdictBadge from './VerdictBadge.vue'

const props = defineProps<{ problem: Exercise }>()
const emit = defineEmits<{ close: [] }>()
const dialog = ref<HTMLDialogElement>()
onMounted(() => dialog.value?.showModal())
onBeforeUnmount(() => dialog.value?.close())
const { data, error, retry } = useLoad(signal =>
  request<Page<HistoryRow>>('/submissions?problemId=' + props.problem.id + '&pageSize=10', 'GET', undefined, signal))
watch(() => [props.problem.lastEvaluationId,props.problem.inProgress], retry)
const current = computed(() => (data.value?.items ?? []).filter(row => row.revision === props.problem.revision).reverse())
const highlight = ref<number>()
const selected = computed(() => current.value.find(row => row.id === highlight.value) ?? current.value.at(-1))
const history = computed(() => ({ path:'/submissions', query:{problemId:props.problem.id} }))
</script>

<template>
  <dialog ref="dialog" aria-labelledby="drawer-title" @close="emit('close')" @click.self="dialog?.close()">
    <section>
      <div class="between">
        <h2 class="row"><History :size="19"/>练习记录</h2>
        <button class="icon" aria-label="关闭练习记录" @click="dialog?.close()"><X/></button>
      </div>
      <div class="body stack">
        <div class="row title">
          <TopicIcon :title="problem.title" /><h2 id="drawer-title">{{ problem.title }}</h2>
          <span class="badge">{{ difficulties[problem.difficulty] || problem.difficulty }}</span>
        </div>
        <div class="muted row"><Clock3 :size="15"/>{{ problem.timeLimitMs }} ms <Cpu :size="15"/>{{ problem.memoryMb }} MB</div>
        <div class="stats">
          <span>本版提交 <b>{{ problem.attempts }} 次</b></span>
          <span>{{ problem.simulatedScore ? '模拟最高分' : '最高分' }}<b>{{ problem.bestScore ?? '—' }}</b></span>
        </div>
        <RouterLink v-if="problem.bestEvaluationId" :to="'/evaluations/'+problem.bestEvaluationId" class="row best">
          <Trophy :size="17"/>打开最高分报告<ArrowUpRight :size="16"/>
        </RouterLink>
        <div v-if="current.length > 1 && selected" class="timeline" @mouseleave="highlight=undefined">
          <div class="between">
            <h3>本版得分趋势</h3>
            <small>近 {{ current.length }} 次 · 从早到晚</small>
          </div>
          <div class="bars">
            <RouterLink v-for="(item,i) in current" :key="item.id" :to="'/evaluations/'+item.evaluationId"
              :class="{ highlight: selected.id===item.id, mock: simulated(item) }"
              :aria-label="dateTime(item.createdAt)+(item.scoreValid ? ' 得分 '+item.totalScore : ' 无成绩')"
              @focus="highlight=item.id" @blur="highlight=undefined" @mouseenter="highlight=item.id">
              <b>{{ item.scoreValid ? item.totalScore : '—' }}</b>
              <i v-if="item.scoreValid" :style="{ height:(item.totalScore ?? 0)*.68+'px',animationDelay:i*45+'ms' }"/>
            </RouterLink>
          </div>
          <div class="between reading">
            <small>{{ dateTime(selected.createdAt) }}</small>
            <small>{{ simulated(selected) ? '模拟 · ' : '' }}{{ selected.verdict ? verdicts[selected.verdict] : statuses[selected.status] }} · {{ selected.scoreValid ? selected.totalScore + ' 分' : '无成绩' }}</small>
          </div>
        </div>
        <div class="between">
          <h3>最近提交</h3>
          <RouterLink :to="history">查看全部</RouterLink>
        </div>
        <LoadState v-if="!data" :error="error" @retry="retry"/>
        <div v-else>
          <p v-if="!data.items.length" class="muted">还没有提交，完成第一次练习后就可以在这里回看。</p>
          <RouterLink v-for="row in data.items" :key="row.id" class="entry" :to="'/evaluations/'+row.evaluationId">
            <span>
              <time>{{ dateTime(row.createdAt) }}</time>
              <small>{{ row.revision === problem.revision ? '' : '旧题面 · ' }}{{ simulated(row) ? '模拟 · ' : '' }}{{ statuses[row.status] }}</small>
            </span>
            <VerdictBadge :verdict="row.verdict"/>
            <b>{{ row.scoreValid ? row.totalScore : '—' }}</b>
            <ArrowUpRight :size="15"/>
          </RouterLink>
        </div>
      </div>
      <footer class="row">
        <RouterLink v-if="problem.lastSubmissionId" :to="'/problems/'+problem.id" class="button">从头练习</RouterLink>
        <RouterLink :to="resume(problem)" class="button primary">{{ problem.lastSubmissionId ? '继续上次代码' : '开始练习' }} <ArrowRight/></RouterLink>
      </footer>
    </section>
  </dialog>
</template>

<style scoped>
dialog { margin:0 0 0 auto; border:0; padding:0; width:min(100%,470px); max-width:100%; max-height:none; background:var(--surface); color:var(--ink); box-shadow:-25px 0 80px #0a263423 }
dialog[open] { animation:slide .32s cubic-bezier(.17,.84,.32,1) }
dialog::backdrop { background:#071e3059; backdrop-filter:blur(4px) }
@keyframes slide { from { transform:translateX(100%) } }
section { height:100dvh; display:flex; flex-direction:column }
section > .between,footer { padding:20px 26px; border-bottom:1px solid var(--line) }
footer { border-top:1px solid var(--line); border-bottom:0; padding-bottom:max(20px,env(safe-area-inset-bottom)) }
footer .primary { flex:1 }
.body { overflow:auto; flex:1; padding:24px 26px; gap:16px }
.title h2 { flex:1 }
.stats { display:grid; grid-template-columns:1fr 1fr; border-radius:15px; background:var(--tint); padding:18px 24px; color:var(--blue); font-weight:600 }
.stats span + span { border-left:1px solid #1282763b; padding-left:24px }
.stats b { display:block; font-size:26px; color:var(--ink) }
.best { font-size:13px; margin:-3px 0 10px }
.timeline { padding-bottom:12px }
.timeline .between { gap:5px }
.timeline small { font-size:12px }
.bars { display:flex; gap:3px; border-bottom:1px solid var(--line); margin-block:8px; background:repeating-linear-gradient(to top,transparent 0 33px,var(--line) 33px 34px,transparent 34px 34.5px) }
.bars a { flex:1; min-width:0; font-size:11px; display:flex; flex-direction:column; align-items:center; justify-content:flex-end; gap:4px; height:100px; color:var(--muted); border-radius:6px 6px 0 0 }
.bars .highlight { background:var(--tint); color:var(--blue) }
.bars i { width:55%; max-width:32px; background:linear-gradient(#35cfa9,#08847c); border-radius:5px 5px 0 0; transform-origin:bottom; animation:rise .48s ease-out backwards }
.bars .mock i { background:linear-gradient(#ffcc74,#d78c3e) }
.bars b { text-align:center; padding-bottom:2px }
@keyframes rise { from { transform:scaleY(0) } }
@media(max-width:410px) { .bars a { font-size:10px } }
.entry { display:grid; grid-template-columns:minmax(0,1fr) auto auto auto; align-items:center; gap:13px; padding:15px 0; border-top:1px solid var(--line); color:var(--ink) }
.entry:hover { color:var(--blue) }
.entry time,.entry small { display:block; font-size:12px }
.entry b { text-align:right; min-width:36px; font-size:17px }
@media(max-width:450px) { .body,footer,section > .between { padding:16px } .entry { gap:6px } }
</style>
