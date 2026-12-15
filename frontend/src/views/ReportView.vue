<script setup lang="ts">
import { computed, nextTick, onBeforeUnmount, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { GitCompare, ArrowLeft, CircleCheck, Download, History, RefreshCw, Lightbulb, Sparkles, Clock3, UserRound, ArrowRight } from '@lucide/vue'
import { ApiError, message, request, teacher, useLoad } from '../api'
import { dateTime, statuses, terminal } from '../format'
import type { Dictionary, Dimension, HistoryRow, Judge, Report, Standards, Submission, Ticket } from '../types'
import EvaluationModes from '../components/EvaluationModes.vue'
import EvaluationProgress from '../components/EvaluationProgress.vue'
import LoadState from '../components/LoadState.vue'
import CodeEditor from '../components/CodeEditor.vue'
import SourceComparison from '../components/SourceComparison.vue'
import ScoreDial from '../components/ScoreDial.vue'
import TypeScale from '../components/TypeScale.vue'
import { fontSize } from '../editorPreferences'
import ScorePanel from '../components/ScorePanel.vue'
import TestResults from '../components/TestResults.vue'
import VerdictBadge from '../components/VerdictBadge.vue'
import StudyCard from '../components/StudyCard.vue'

const router = useRouter()
const path = '/evaluations/' + useRoute().params.id
const phase = ref<HistoryRow>()
const busy = ref(false)
const exporting = ref(false)
const download = new AbortController()
onBeforeUnmount(() => download.abort())
const failure = ref('')
const tab = ref('feedback')
const compareSource = ref(false)
const linkedCases = ref<number[]>([])
const tabs = ref<HTMLElement>()
const sourceIndex = ref<number>()
const sourceTag = computed(() => sourceIndex.value == null ? undefined : tags.value[sourceIndex.value])
const returnLink = ref<HTMLButtonElement>()
const diagnostics = ref<HTMLElement>()
function changeTab(key: string) {
  compareSource.value = false
  sourceIndex.value = undefined
  linkedCases.value = []
  tab.value = key
}

async function showSource(index: number) {
  compareSource.value = false
  sourceIndex.value = index
  tab.value = 'source'
  await nextTick()
  returnLink.value?.focus({ preventScroll: true })
  tabs.value?.scrollIntoView({ block: 'start' })
}

async function returnToDiagnosis() {
  const index = sourceIndex.value
  changeTab('feedback')
  await nextTick()
  const link = diagnostics.value?.querySelector<HTMLButtonElement>(`[data-location="${index}"]`)
  link?.focus({ preventScroll: true })
  link?.scrollIntoView({ block: 'center' })
}

async function showCases(ids: number[] = []) {
  linkedCases.value = ids
  tab.value = 'tests'
  await nextTick()
  tabs.value?.scrollIntoView({ block: 'start' })
}
const { data, error, retry } = useLoad(async signal => {
  const get = <T,>(url: string) => request<T>(url, 'GET', undefined, signal)
  phase.value = undefined
  while (!signal.aborted) {
    const entry = await get<HistoryRow>(path + '/status')
    signal.throwIfAborted()
    if (terminal(entry.status)) {
      // Keep the progress panel mounted while the individual report sections arrive.
      if (!phase.value) phase.value = entry
      break
    }
    phase.value = entry
    await new Promise(resolve => setTimeout(resolve, 1100))
  }
  signal.throwIfAborted()
  const report = await get<Report>(path)
  async function versioned<T extends { version: string }>(url: string) {
    try {
      const result = await get<T>(url + '?version=' + encodeURIComponent(report.ruleVersion))
      return result.version === report.ruleVersion ? result : null
    } catch (error) {
      if (error instanceof ApiError && error.status === 404) return null
      throw error
    }
  }
  const [submission, judge, dimensions, rules, dictionary] = await Promise.all([
    get<Submission>('/submissions/' + report.submissionId),
    report.judgeId ? get<Judge>('/judge-results/' + report.judgeId) : null,
    get<Dimension[]>(path + '/dimensions'),
    versioned<Standards>('/evaluation-standards'),
    versioned<Dictionary>('/error-categories'),
  ])
  return { report, submission, judge, dimensions, rules, dictionary }
})
const report = computed(() => data.value?.report)
const lineCount = computed(() => data.value?.submission.sourceCode.split(/\r\n?|\n/).length ?? 0)
function validRange(start: number, end: number) {
  return Number.isInteger(start) && Number.isInteger(end) && start > 0 && end >= start && end <= lineCount.value
}
const tags = computed(() => {
  const r = report.value
  if (!r) return []
  return r.primaryError ? [r.primaryError, ...r.secondaryErrors] : r.secondaryErrors
})
// Older evidence arrays included internal test case keys. Keep source excerpts intact.
function visibleEvidence(lines: string[]) {
  return lines.filter(line => !/^#\d+ [A-Z_]+$/.test(line) && !/^关联失败用例 \[/.test(line))
}
const sources: Record<string, string> = { RULE:'规则', HYBRID:'规则与模型', LLM:'模型' }

async function exportSummary() {
  if (!report.value || exporting.value) return
  exporting.value = true
  failure.value = ''
  const id = report.value.evaluationId
  try {
    // 教师的完整报告含私有数据。两种角色都只下载集成接口提供的摘要。
    const summary = await request('/integrations/evaluations/' + id, 'GET', undefined, download.signal)
    download.signal.throwIfAborted()
    const blob = new Blob([JSON.stringify(summary, null, 2)], { type: 'application/json' })
    const link = document.createElement('a')
    link.href = URL.createObjectURL(blob)
    link.download = `codelens-evaluation-${id}.json`
    link.click()
    setTimeout(() => URL.revokeObjectURL(link.href), 1000)
  } catch (e) {
    failure.value = '导出失败。' + message(e)
  } finally {
    exporting.value = false
  }
}

async function repeat() {
  if (!report.value || busy.value || !confirm('将复用原判题证据创建新评测，在线模型可能产生费用。确定复评？')) return
  busy.value = true
  failure.value = ''
  try {
    const result = await request<Ticket>('/submissions/' + report.value.submissionId + '/evaluations', 'POST')
    await router.push('/evaluations/' + result.evaluationId)
  } catch (e) {
    failure.value = message(e)
  } finally {
    busy.value = false
  }
}
</script>

<template>
  <div class="stack report">
    <div class="between">
      <RouterLink class="back" to="/evaluations"><ArrowLeft />评测历史</RouterLink>
      <RouterLink v-if="report" class="row" :to="{ path:'/evaluations', query:{submissionId:report.submissionId} }">
        <History :size="16" />本次提交的全部评测
      </RouterLink>
    </div>
    <EvaluationProgress v-if="!data && !error && phase && !terminal(phase.status)" :entry="phase" />
    <LoadState v-else-if="!data || !report" :error="error" @retry="retry" />
    <template v-else>
      <header class="observatory">
        <ScoreDial v-if="data.dimensions.length" :score="report.scoreValid ? report.totalScore : null"/>
        <div class="identity">
          <div class="row">
            <h1>{{ data.submission.problem.title }}</h1>
            <VerdictBadge :verdict="report.verdict" />
            <span class="badge" :class="report.status === 'COMPLETED' ? 'good' : 'warn'">{{ statuses[report.status] }}</span>

          </div>
          <p class="muted row meta">
            <template v-if="teacher"><UserRound :size="15"/>{{ phase?.studentName }}</template>
            <Clock3 :size="15"/>{{ dateTime(report.createdAt) }}
            <EvaluationModes :modes="report"/>
          </p>
        </div>
        <div class="row operations">
          <StudyCard :report="report" :submission="data.submission" :rows="data.dimensions" :dictionary="data.dictionary" />
          <button :disabled="busy || exporting" @click="exportSummary" title="下载本轮评测的 JSON 摘要，不含源码、用例或参考答案">
            <Download />{{ exporting ? '正在导出…' : '导出评测摘要' }}
          </button>
          <button v-if="teacher && report.judgeId && report.verdict !== 'SYSTEM_ERROR'" class="primary" :disabled="busy || exporting" @click="repeat"><RefreshCw />发起复评</button>
          <RouterLink v-if="!teacher" class="button primary" :to="{path:'/problems/'+data.submission.problem.id,query:{from:report.submissionId}}">继续修改<ArrowRight/></RouterLink>
        </div>
      </header>
      <p v-if="!data.rules || !data.dictionary" class="notice">规则 {{ report.ruleVersion }} 资料不完整，缺失的名称以原始编码显示。已保存的成绩不变。</p>
      <p v-if="failure" class="alert" role="alert">{{ failure }}</p>
      <p v-if="report.status === 'FAILED'" class="alert" role="alert">
        系统未完成评测，未计入学生错误。{{ report.failure }}
        <template v-if="report.judgeMode === 'MOCK' && report.verdict === 'SYSTEM_ERROR'">
          本轮使用模拟判题，未编译源码。{{ teacher ? '请在启用 Docker 判题后让学生重新提交。' : '点击「继续修改」可恢复源码，确认编辑器显示「Docker 真实判题」后重新提交。' }}
        </template>
      </p>
      <p v-else-if="report.status === 'PARTIAL'" class="notice">
        <strong>本轮无有效总分。</strong> 已评分的分项仍可参考，「—」表示未评分，不是零分。{{ report.failure }}
      </p>
      <p v-if="report.judgeMode === 'MOCK' && report.status !== 'FAILED'" class="notice">
        这次判题回放了预置结果，没有实际编译或执行提交的源码。
      </p>

      <div class="analysis-grid" :class="{unscored:!data.dimensions.length}">
        <ScorePanel v-if="data.dimensions.length" :report="report" :submission="data.submission" :rows="data.dimensions" :rules="data.rules" />
        <section ref="diagnostics" class="panel review">
          <div ref="tabs" class="tabs">
            <button v-for="(name,key) in {feedback:'诊断与反馈',tests:'测试详情',source:'提交源码',snapshot:'题目快照'}"
              :key="key" :class="{active:tab === key}" :aria-pressed="tab === key" @click="changeTab(key)">{{ name }}</button>
          </div>
          <div class="stack pad" :key="tab">
            <template v-if="tab === 'feedback'">
              <div v-if="data.judge?.compileLog && report.verdict === 'CE'">
                <h3>编译信息</h3><pre>{{ data.judge.compileLog }}</pre>
              </div>
              <p v-if="!tags.length && !report.feedback" class="muted">本轮未生成有效诊断与反馈。</p>
              <article v-for="(tag,i) in tags" :key="i" class="diagnosis">
                <div class="row">
                  <template v-if="tag.category === 'NO_ERROR'"><CircleCheck color="var(--green)" /><h3>未发现明确问题</h3></template>
                  <template v-else>
                    <span class="badge" :class="tag.verificationStatus === 'POTENTIAL' ? 'warn' : 'bad'">{{ tag.verificationStatus === 'POTENTIAL' ? '潜在问题' : tag === report.primaryError ? '主错误' : '附加错误' }}</span>
                    <h3>{{ data.dictionary?.categories[tag.category]?.name || tag.category }} · {{ data.dictionary?.categories[tag.category]?.subtypes[tag.subtype] || tag.subtype }}</h3>
                  </template>
                  <button v-if="tag.location && validRange(tag.location.startLine, tag.location.endLine)"
                    class="link locate" :data-location="i" @click="showSource(i)">
                    定位源码 · 第 {{ tag.location.startLine }}{{ tag.location.startLine === tag.location.endLine ? '' : '–'+tag.location.endLine }} 行<ArrowRight/>
                  </button>
                </div>
                <p v-if="teacher || report.llmMode === 'MOCK'">{{ tag.reason }}</p>
                <pre v-if="visibleEvidence(tag.evidence).length">{{ visibleEvidence(tag.evidence).join('\n') }}</pre>
                <p class="advice"><Lightbulb :size="17"/><strong>修改建议</strong> {{ tag.suggestion }}</p>
                <div class="between evidence">
                  <span class="muted">来源 · {{ sources[tag.source] ?? tag.source }}
                    <template v-if="tag.confidence != null">　模型自评置信度 {{ tag.confidence }}</template>
                  </span>
                  <button v-if="tag.caseIds?.length" class="link" @click="showCases(tag.caseIds)">
                    查看关联用例 ({{ tag.caseIds.length }})<ArrowRight/>
                  </button>
                </div>
              </article>
              <div v-if="report.feedback" class="teaching">
                <h3 class="row"><Sparkles :size="18"/>教学反馈</h3>
                <template v-if="teacher || report.llmMode === 'MOCK'">
                <p>{{ report.feedback.summary }}</p>
                <div v-if="report.feedback.strengths.length"><b>做得好的地方</b>
                  <ul><li v-for="(line,i) in report.feedback.strengths" :key="i">{{ line }}</li></ul>
                </div>
                <div v-if="report.feedback.improvements.length"><b>改进方向</b>
                  <ul><li v-for="(line,i) in report.feedback.improvements" :key="i">{{ line }}</li></ul>
                </div>
                </template>
                <p v-else-if="report.verdict === 'CE'">先根据编译信息修复首处错误，再次编译确认。编译通过后，系统才会运行测试用例并评分。</p>
                <p v-else-if="report.testSummary">
                  普通用例通过 {{ report.testSummary.normalPassed }} / {{ report.testSummary.normalTotal }}，
                  边界用例通过 {{ report.testSummary.boundaryPassed }} / {{ report.testSummary.boundaryTotal }}。
                  {{ report.verdict === 'AC' ? '所有测试均通过，可以对照评分依据继续优化代码。' : '先查看未通过的用例，再对照上方诊断调整代码。' }}
                </p>
                <button v-if="report.verdict !== 'CE'" class="link" @click="showCases()">查看用例结果<ArrowRight/></button>
              </div>
            </template>
            <template v-else-if="tab === 'tests'">
              <div v-if="linkedCases.length" class="between notice">
                本条诊断关联的失败用例
                <button class="link" @click="linkedCases = []">显示全部用例</button>
              </div>
              <TestResults v-if="report.judgeId" :judge-id="report.judgeId" :linked="linkedCases" />
              <p v-else>本轮没有判题记录</p>
            </template>
            <template v-else-if="tab === 'source'">
              <div class="between">
                <h3>C++17 · {{ dateTime(data.submission.createdAt) }}</h3>
                <TypeScale v-if="!compareSource" v-model="fontSize"/>
                <button class="link" :aria-expanded="compareSource" @click="compareSource = !compareSource">
                  <GitCompare/>{{ compareSource ? '返回本次源码' : '对比历史源码' }}
                </button>
              </div>
              <div v-if="sourceTag?.location" class="source-note">
                <div class="between">
                  <strong>第 {{ sourceTag.location.startLine }}{{ sourceTag.location.startLine === sourceTag.location.endLine ? '' : '–'+sourceTag.location.endLine }} 行 · {{ data.dictionary?.categories[sourceTag.category]?.subtypes[sourceTag.subtype] || sourceTag.subtype }}</strong>
                  <button ref="returnLink" class="link" @click="returnToDiagnosis"><ArrowLeft/>返回诊断</button>
                </div>
                <p>{{ sourceTag.suggestion }}</p>
              </div>
              <SourceComparison v-if="compareSource" :current="data.submission"/>
              <CodeEditor v-else :key="sourceIndex" readonly :initial-range="sourceTag?.location ?? undefined"
                :model-value="data.submission.sourceCode" label="提交源码" />
            </template>
            <template v-else>
              <h3>{{ data.submission.problem.title }} · 提交时的题目</h3>
              <div v-for="(label,key) in {description:'题目描述',inputSpec:'输入格式',outputSpec:'输出格式'}" :key="key">
                <b>{{ label }}</b><p class="prose">{{ data.submission.problem[key] }}</p>
              </div>
              <div class="muted">时间限制 {{ data.submission.problem.timeLimitMs }} ms · 内存限制 {{ data.submission.problem.memoryMb }} MB</div>
              <details v-if="teacher && !Array.isArray(data.submission.snapshot)">
                <summary>提交时的参考答案</summary>
                <div><pre>{{ data.submission.snapshot.problem.referenceCode }}</pre></div>
              </details>
            </template>
          </div>
        </section>
      </div>
      <div class="muted row foot">
        <span>评分规则 {{ report.ruleVersion }}</span>
        <span>提示词版本 {{ report.promptVersion }}</span>
        <span v-if="data.judge">{{ data.judge.environment }}</span>
      </div>
    </template>
  </div>
</template>

<style scoped>
.report { gap:14px }
.observatory {
  background:#04162a url(/scenes/observatory.webp) right 55% / auto 145% no-repeat;
  border-radius:24px; min-height:214px; color:white; padding:22px clamp(22px,2.6vw,42px);
  display:grid; grid-template-columns:auto minmax(0,1fr); align-items:center; gap:12px 28px;
  box-shadow:0 8px 20px #001c3012; isolation:isolate; position:relative; overflow:hidden;
}
.observatory::before { content:""; position:absolute; inset:0; z-index:-1; background:linear-gradient(90deg,#03152a 20%,#03152ae8 47%,transparent 71%) }
.observatory .dial { grid-row:1/3 }
.identity { align-self:end; max-width:67% }
.identity .meta { font-size:13px; color:#c8e6ed; margin-top:10px }
.identity :deep(.badge) { border-radius:6px }
.operations { align-self:start; gap:9px }
.operations > :is(button,a) { min-height:37px; font-size:13px; border-radius:22px; padding:6px 13px }
.operations > :is(button,a):not(.primary) { background:#ffffff12; border:1px solid #b9dfec59; color:#ecfaff }
.operations > :is(button,a):hover:not(.primary) { background:#ffffff24 }
.operations .primary { color:#0b3841; background:#74ecd2 }
.analysis-grid { display:grid; grid-template-columns:minmax(326px,31%) minmax(0,1fr); gap:18px; align-items:start }
.analysis-grid.unscored { grid-template-columns:minmax(0,1fr) }
.review .tabs { position:sticky; top:0; background:var(--surface); z-index:2; border-radius:18px 18px 0 0 }
.review .tabs + div { scroll-margin-top:60px }
.review :deep(.cm-editor) { height:clamp(290px,43vh,630px) }
@media(max-width:1050px) {
  .observatory { background-position:78% 53%; gap:12px 18px }
  .observatory::before { background:linear-gradient(90deg,#03152afb 20%,#03152ad6 54%,transparent 88%) }
}
@media(max-width:820px) {
  .analysis-grid { grid-template-columns:minmax(0,1fr) }
  .analysis-grid .review { grid-row:1 }
  .identity { max-width:100% }
  .operations { grid-column:1/-1 }
  .observatory { background-position:65% center; background-size:cover; min-height:0 }
  .observatory::before { background:linear-gradient(90deg,#03152afa,#03152ac9 45%,#03152a40) }
  .observatory .dial { grid-row:auto }
}
@media(max-width:640px) {
  .observatory { padding:16px; gap:14px 12px; border-radius:19px }
  .identity h1 { width:100%; font-size:21px }
  .identity .row { gap:5px }
  .identity .meta { font-size:11px; margin-top:6px }
  .operations { gap:6px }
  .operations > :is(button,a) { font-size:12px; padding-inline:9px; gap:4px }
  .operations :deep(svg) { width:15px }
  .report > .between { gap:8px }
}
.report > .notice { font-size:13px; padding-block:9px }
.source-note { border-left:3px solid #dda52e; background:var(--card-wash); padding:12px 16px; border-radius:6px }
.source-note p { color:var(--subink); margin-top:6px }
.locate { font-size:13px; margin-left:auto; min-height:34px; scroll-margin-top:70px }
.meta svg:not(:first-child) { margin-left:8px }
.diagnosis { padding:0 0 20px; border-bottom:1px solid var(--line) }
.diagnosis:last-child { border:0; padding:0 }
.diagnosis h3 { font-size:17px }
.advice { padding:12px 16px; border-radius:10px; background:var(--accent-wash) }
.evidence { margin-top:13px; gap:7px }
.evidence button { font-size:13px }
.diagnosis .muted { font-size:12px }
.diagnosis pre { background:#132e3c; color:#d9f8f1; padding:16px 20px; line-height:1.85 }
.diagnosis p,pre,.teaching > div,.teaching p,.teaching button { margin-top:13px }
.advice { color:var(--subink) }
.advice strong { color:var(--ink); margin-right:8px }
.advice svg { color:var(--blue); vertical-align:middle; margin-right:6px }
.teaching { background:var(--card-wash); border:1px solid var(--line); border-radius:14px; padding:19px 22px; color:var(--subink) }
.teaching h3 { color:var(--blue) }
.muted { overflow-wrap:anywhere }
.foot { justify-content:center; font-size:12px }
.foot span + span:before { content:'·'; margin-right:10px }
@media(max-width:600px) {
  .between button,.between .button { padding-inline:10px; font-size:13px }
  .between a { font-size:13px }
  .foot { justify-content:start }
}
</style>
