<script setup lang="ts">
import { computed } from 'vue'
import { dimensions } from '../format'
import type { Dimension, Report, Standards } from '../types'

const props = defineProps<{ report: Report, rows: Dimension[], rules: Standards | null }>()
const score = computed(() => props.report.scoreValid ? props.report.totalScore : null)
const items = computed(() => Object.entries(dimensions).flatMap(([name, title]) => {
  const row = props.rows.find(d => d.dimension === name)
  return row ? [{ ...row, title }] : []
}))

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
  <section class="panel">
    <div class="scores">
      <div class="dial" aria-label="综合得分">
        <svg viewBox="0 0 120 120" fill="none" aria-hidden="true">
          <circle cx="60" cy="60" r="52" stroke="#e9eef8" stroke-width="9"/>
          <circle v-if="score != null && score > 0" cx="60" cy="60" r="52" stroke="var(--blue)" stroke-width="9"
            transform="rotate(-90 60 60)" stroke-linecap="round" pathLength="100" :stroke-dasharray="score + ' 100'" />
        </svg>
        <strong data-testid="total-score">{{ score ?? '—' }}</strong>
        <span class="muted">{{ score == null ? '无综合评分' : '综合得分 / 100' }}</span>
      </div>
      <div class="stack metrics">
        <div v-for="item in items" :key="item.dimension" class="metric">
          <span>{{ item.title }}</span>
          <div class="track"><div v-if="item.score != null" :style="{width: (100 * item.score / item.maximum)+'%'}" /></div>
          <span class="muted"><b>{{ item.score ?? '—' }}</b> / {{ item.maximum }}</span>
        </div>
      </div>
      <div class="results">
        <h3>测试通过情况</h3>
        <template v-if="report.testSummary && report.verdict !== 'CE'">
          <div class="between"><span>普通用例</span><b>{{ report.testSummary.normalPassed }} / {{ report.testSummary.normalTotal }}</b></div>
          <div class="between"><span>边界用例</span><b>{{ report.testSummary.boundaryPassed }} / {{ report.testSummary.boundaryTotal }}</b></div>
        </template>
        <p v-else>未执行测试</p>
      </div>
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
.scores { display:grid; grid-template-columns:170px 1fr 230px; align-items:center; gap:5%; padding:30px 4% }
.dial { position:relative; width:164px; height:164px; display:flex; flex-direction:column; align-items:center; justify-content:center; margin:auto }
.dial svg { position:absolute; inset:0 }
.dial strong { font-size:36px; letter-spacing:-1px; font-weight:800 }
.metric { display:grid; grid-template-columns:80px 1fr 84px; align-items:center; font-weight:600 }
.metric span:last-child { text-align:right }
.metric b { color:var(--ink); font-size:15px }
.track { height:9px; background:#edf1f8; border-radius:8px; overflow:hidden }
.track div { height:100%; background:var(--blue); border-radius:8px }
.metric:nth-child(2) .track div { background:#0b9b73 }
.metric:nth-child(3) .track div { background:#8362de }
.metric:nth-child(4) .track div { background:#e59432 }
.results { display:grid; gap:16px; border-left:1px solid var(--line); padding-left:16% }
.results .between,.results p { color:var(--muted) }
.results b { color:var(--ink) }
details { border:0; border-top:1px solid var(--line); border-radius:0; padding:0 10px; color:var(--blue) }
details .stack { color:var(--ink); grid-template-columns:repeat(2,minmax(0,1fr)) }
@media(max-width:900px) {
  .scores { grid-template-columns:150px 1fr; gap:20px }
  .dial { width:140px; height:140px }
  .results { grid-column:1/-1; display:flex; flex-wrap:wrap; border:0; padding:0 }
}
@media(max-width:610px) {
  .scores,details .stack { grid-template-columns:minmax(0,1fr) }
  .results { justify-content:space-between; gap:6px }
  .results h3 { width:100% }
}
</style>
