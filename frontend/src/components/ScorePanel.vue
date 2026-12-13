<script setup lang="ts">
import { computed, ref, onBeforeUnmount, nextTick } from 'vue'
import { CircleCheck, CircleMinus, ChartNoAxesCombined, ChartSpline, ArrowUpRight, X } from '@lucide/vue'
import FlowLines from './FlowLines.vue'
import { request, message, query } from '../api'
import { dateTime, dimensions } from '../format'
import type { Dimension, Report, Standards, Page, HistoryRow, Submission } from '../types'

const props = defineProps<{ report: Report, submission: Submission, rows: Dimension[], rules: Standards | null }>()
const score = computed(() => props.report.scoreValid ? props.report.totalScore : null)
const items = computed(() => Object.entries(dimensions).flatMap(([name, title]) => {
  const row = props.rows.find(d => d.dimension === name)
  return row ? [{ ...row, title }] : []
}))

// Each axis uses the fraction earned, so a full 10 and a full 50 have equal radii.
function coordinates(rows: Dimension[]) {
  return rows.map((row,i) => {
    const r = 91 * (row.score ?? 0) / row.maximum
    return [170 + [0,1,0,-1][i]*r, 132 + [-1,0,1,0][i]*r]
  })
}
const vertices = computed(() => coordinates(items.value))
const points = computed(() => vertices.value.map(point => point.join(',')).join(' '))
const complete = computed(() => items.value.length === 4 && items.value.every(item => item.score !== null))
const axisLabels = [[170,22],[302,137],[170,252],[38,137]]
const comparePanel = ref<HTMLElement>()
const comparing = ref(false)
const fetching = ref(false)
const compareError = ref('')
const choices = ref<HistoryRow[]>()
const baseline = ref<HistoryRow>()
const reference = ref<Dimension[]>([])
const overlay = computed(() => coordinates(reference.value).map(p => p.join(',')).join(' '))
const controller = new AbortController()
onBeforeUnmount(() => controller.abort())

function change(value: number, previous: number) {
  const diff = Math.round((value-previous)*100)/100
  return diff > 0 ? '+' + diff : diff === 0 ? '持平' : String(diff)
}
async function compare(id?: number) {
  if (fetching.value) return
  comparing.value = fetching.value = true
  await nextTick()
  if (comparePanel.value && comparePanel.value.getBoundingClientRect().top < 0)
    comparePanel.value.scrollIntoView({ block: 'start' })
  compareError.value = ''
  reference.value = []
  const get = <T,>(url: string) => request<T>(url, 'GET', undefined, controller.signal)
  const { submission, report } = props
  try {
    if (!choices.value) {
      const list = await get<Page<HistoryRow>>('/evaluations' + query({
        problemId: submission.problem.id, studentId: submission.studentId, endTime: report.createdAt,
        scoreValid: 'true', pageSize:100,
      }))
      choices.value = list.items.filter(entry => entry.revision === submission.problem.revision &&
        entry.ruleVersion === report.ruleVersion && entry.judgeMode === report.judgeMode &&
        entry.llmMode === report.llmMode && entry.scoreValid && entry.id !== report.evaluationId)
    }
    const row = choices.value.find(item => item.id === id) ?? choices.value[0]
    baseline.value = row
    if (!row) return
    const dims = await get<Dimension[]>('/evaluations/'+row.id+'/dimensions')
    reference.value = items.value.map(item => {
      const dim = dims.find(d => d.dimension===item.dimension)
      if (!dim || dim.maximum!==item.maximum || dim.score==null) throw new Error('该轮评分维度不完整或满分不同，无法对比。')
      return dim
    })
  } catch (e) {
    compareError.value = message(e)
  } finally { fetching.value = false }
}

function basis(row: Dimension) {
  if (row.score == null) return ['未评分']
  if (row.dimension === 'correctness' || row.dimension === 'boundary') {
    return [(row.dimension === 'correctness' ? '普通' : '边界') + '测试通过 ' + row.basis]
  }
  // The student-safe online response is plain text. Other responses contain JSON marks.
  if (!row.basis.startsWith('{')) return [row.basis]
  try {
    const marks: Record<string,{points: number, basis:string}> = JSON.parse(row.basis)
    return Object.entries(marks).map(([key, mark]) => {
      const metric = props.rules?.metrics[key]
      return [metric?.title || key, mark.points + (metric ? '/' + metric.max : ''), mark.basis].join(' · ')
    })
  } catch {
    return [row.basis]
  }
}
</script>

<template>
  <section class="panel scoring">
    <div v-if="comparing" ref="comparePanel" class="comparison" aria-live="polite">
      <div class="between">
        <h3 class="row"><ChartSpline :size="18"/>历史成绩对比</h3>
        <button class="icon" aria-label="关闭对比" @click="comparing=false"><X/></button>
      </div>
      <div v-if="baseline && choices?.length" class="row pick">
        <select :value="baseline.id" :disabled="fetching" aria-label="对比的历史成绩"
          @change="compare(Number(($event.target as HTMLSelectElement).value))">
          <option v-for="entry in choices" :key="entry.id" :value="entry.id">{{ dateTime(entry.createdAt) }} · {{ entry.totalScore }} 分</option>
        </select>
        <RouterLink class="row" :to="'/evaluations/'+baseline.id">历史报告<ArrowUpRight :size="14"/></RouterLink>
      </div>
      <p v-if="fetching" class="muted">正在读取历史成绩…</p>
      <p v-else-if="compareError" class="alert">{{ compareError }}</p>
      <div v-else-if="reference.length && score !== null && baseline?.totalScore != null" class="row key">
        <span>本次 {{ score }} 分</span><span>历史 {{ baseline.totalScore }} 分</span>
        <strong>总分变化 {{ change(score, baseline.totalScore) }}</strong>
      </div>
      <p v-else class="muted">在此前最近 100 轮有效评测中，没有相同题目版本、评分规则和评测模式的记录。</p>
    </div>
    <div class="scores" :class="{ compact: !complete }">
      <div class="summary">
        <FlowLines />
        <div class="row"><ChartNoAxesCombined :size="18" />{{ score === null ? '无综合评分' : '综合得分' }}</div>
        <div class="number"><strong data-testid="total-score">{{ score ?? '—' }}</strong><span v-if="score !== null"> / 100</span></div>
        <div v-if="report.testSummary && report.verdict !== 'CE'" class="counts">
          <div v-for="(group,i) in [{name:'普通用例',pass:report.testSummary.normalPassed,total:report.testSummary.normalTotal},{name:'边界用例',pass:report.testSummary.boundaryPassed,total:report.testSummary.boundaryTotal}]" :key="i" class="row">
            <component :is="group.pass===group.total ? CircleCheck : CircleMinus" :size="16"/>
            {{ group.name }}<b>{{ group.pass }} / {{ group.total }}</b>
          </div>
        </div>
        <span v-else>未执行测试</span>
      </div>
      <div v-if="complete" class="chart">
        <svg viewBox="0 0 340 264" role="img" aria-label="四维得分雷达图，各轴按该项满分归一化">
          <defs>
            <linearGradient id="area" x1="0" y1="0" x2=".7" y2="1">
              <stop stop-color="#13bc97" stop-opacity=".52"/>
              <stop offset="1" stop-color="#3ca9de" stop-opacity=".16"/>
            </linearGradient>
          </defs>
          <g stroke="#cddfe0" fill="none">
            <path v-for="r in [91,68.25,45.5,22.75]" :key="r" :d="'M170 '+(132-r)+' L'+(170+r)+' 132 170 '+(132+r)+' '+(170-r)+' 132 Z'" fill="#d4f3ef" fill-opacity=".19"/>
            <path d="M79 132H261 M170 41V223" stroke-dasharray="4 3"/>
          </g>
          <g class="unfold">
            <polygon :points="points" stroke="#08988a" stroke-width="2.5" stroke-linejoin="round" fill="url(#area)"/>
            <circle v-for="([x,y],i) in vertices" :key="i" :cx="x" :cy="y" r="4.8" fill="#fff" stroke="#008a7d" stroke-width="2.5">
              <title>{{ items[i].title }} {{ items[i].score }} / {{ items[i].maximum }}</title>
            </circle>
          </g>
          <polygon v-if="comparing && reference.length" class="overlay" :points="overlay" stroke="#ec9334" stroke-linejoin="round"
            stroke-width="2.5" fill="#eca13a12" stroke-dasharray="5 4"/>
          <text v-for="(item,i) in items" :key="item.dimension" :x="axisLabels[i][0]" :y="axisLabels[i][1]" text-anchor="middle" fill="#36515b" font-size="13" font-weight="650">{{ item.title }}</text>
        </svg>
      </div>
      <div v-if="report.verdict === 'CE'" class="no-score"><h2>先解决编译错误</h2><p>编译未通过，本轮不计入分数。请从编译器报告的第一处错误开始修改。</p></div>
      <div v-else class="metrics">
        <div v-for="(item,i) in items" :key="item.dimension" class="metric">
          <div class="between"><span>{{ item.title }}
              <small v-if="comparing && item.score!==null && reference[i]?.score!=null" class="delta"
                :class="{down: item.score < reference[i].score!}">{{ change(item.score,reference[i].score!) }}</small>
            </span>
            <span class="muted"><b>{{ item.score ?? '—' }}</b> / {{ item.maximum }}</span>
          </div>
          <div class="track"><div v-if="item.score != null" :style="{width: (100 * item.score / item.maximum)+'%'}" /></div>
        </div>
      </div>
    </div>
    <div v-if="!comparing && complete && score!==null" class="compare-action">
      <button class="link" @click="compare()"><ChartSpline/>对比历史成绩</button>
    </div>
    <details v-if="report.verdict !== 'CE'">
      <summary>查看评分依据</summary>
      <div class="stack">
        <div v-for="item in items" :key="item.dimension">
          <h3>{{ item.title }}</h3>
          <p v-for="(line,i) in basis(item)" :key="i" class="muted">{{ line }}</p>
        </div>
      </div>
    </details>
  </section>
</template>

<style scoped>
.scoring { overflow:hidden }
.compare-action { position:relative; height:0; text-align:right }
.compare-action button { margin:15px 25px 0 0 }
.comparison { scroll-margin-top:16px; animation:enter .25s ease; background:var(--paper); padding:14px 22px; display:grid; gap:10px; border-bottom:1px solid var(--line) }
.comparison .pick select { font-size:13px; max-width:100% }
.key { gap:12px 18px; font-size:13px }
.key span:before { content:""; display:inline-block; vertical-align:middle; margin-right:6px; width:20px; border-top:3px solid var(--blue) }
.key span + span:before { border-top:3px dashed #ec9334 }
.delta { font-size:12px; color:var(--green); font-weight:700; margin-left:5px }
.down { color:var(--red) }
.overlay { animation:unfold .65s ease both; transform-origin:170px 132px }
@media(max-width:525px) {
  .compare-action button { margin-right:13px; font-size:12px; gap:4px }
  .comparison { padding:12px 15px }
  .key { gap:7px; font-size:12px }
  .metrics .metric:has(.delta) .between { display:grid; grid-template-columns:1fr }
}
.scores { display:grid; grid-template-columns:minmax(202px,25%) minmax(245px,1fr) minmax(225px,32%); padding:22px; align-items:center; gap:clamp(14px,2vw,30px) }
.scores.compact { grid-template-columns:minmax(210px,28%) 1fr }
.summary { position:relative; overflow:hidden; align-self:stretch; border-radius:16px; background:radial-gradient(ellipse at 100% 26%,#1c6966,transparent 71%),linear-gradient(160deg,#153c49,#102634); color:#cce8e6; padding:24px; display:flex; flex-direction:column; justify-content:center; gap:10px }
.summary .flow { width:190%; left:-48%; color:#6effd627 }
.summary > div { position:relative }
.summary svg:not(.flow) { color:#7df2cb }
.number { display:flex; gap:9px; align-items:baseline }
.number strong { font-size:clamp(46px,4.4vw,68px); line-height:1.24; color:white; letter-spacing:-.055em; font-weight:800 }
.counts { padding-top:15px; border-top:1px solid #ffffff29; display:grid; gap:10px; font-size:13px }
.counts b { margin-left:auto; color:white }
.chart svg { display:block; width:100%; height:264px }
.unfold { transform-origin:170px 132px; animation:unfold 1.05s cubic-bezier(.19,.89,.24,1.15) both }
@keyframes unfold { from { transform:scale(.015); opacity:.15 } to { transform:scale(1); opacity:1 } }
.metrics { display:grid; gap:16px; padding-right:12px }
.metric .between { font-weight:600; margin-bottom:7px }
.metric b { font-size:17px; color:var(--ink) }
.track { height:7px; border-radius:9px; background:var(--track) }
.track div { height:100%; border-radius:inherit; background:linear-gradient(95deg,#079886,#48ccac); transform-origin:left; animation:grow .8s .12s both }
.metric:nth-child(2) .track div { background:linear-gradient(90deg,#3374bc,#61b2ed) }
.metric:nth-child(3) .track div { background:linear-gradient(90deg,#685bba,#a492e7) }
.metric:nth-child(4) .track div { background:linear-gradient(90deg,#db8d34,#ffc368) }
@keyframes grow { from { transform:scaleX(0) } }
.no-score { padding:22px }
.no-score p { margin-top:10px; color:var(--muted) }
details { border:0; border-top:1px solid var(--line); border-radius:0; padding:0 10px; color:var(--blue) }
details .stack { color:var(--ink); grid-template-columns:repeat(2,minmax(0,1fr)); padding-bottom:22px }
@media(max-width:1120px) {
  .scores { grid-template-columns:1fr 1fr }
  .scores:not(.compact) .metrics { grid-column:1/-1; grid-template-columns:1fr 1fr; padding:0 }
}
@media(max-width:640px) {
  .scores,.scores.compact { grid-template-columns:minmax(0,1fr); padding:14px }
  .summary { display:grid; grid-template-columns:1fr auto; padding:16px; gap:4px 12px; align-items:center }
  .number { grid-column:1; gap:5px }
  .number strong { font-size:38px }
  .counts,.summary > span { grid-row:1/3; grid-column:2; border:0; padding:0 }
  .counts .row { gap:5px; font-size:12px }
  .counts svg { display:none }
  .counts b { min-width:32px }
  .chart svg { height:219px }
  .metric .between { gap:3px; font-size:12px }
  .metric b { font-size:14px }
  .no-score { padding:6px }
  details .stack { grid-template-columns:minmax(0,1fr) }
}
</style>
