<script setup lang="ts">
import { computed, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ArrowLeft, CircleCheck, History, RefreshCw } from '@lucide/vue'
import { message, request, teacher, useLoad } from '../api'
import { dateTime, simulated, statuses, terminal } from '../format'
import type { Dictionary, Dimension, HistoryRow, Judge, Report, Standards, Submission, Ticket } from '../types'
import LoadState from '../components/LoadState.vue'
import CodeEditor from '../components/CodeEditor.vue'
import ScorePanel from '../components/ScorePanel.vue'
import TestResults from '../components/TestResults.vue'
import VerdictBadge from '../components/VerdictBadge.vue'

const router = useRouter()
const path = '/evaluations/' + useRoute().params.id
const phase = ref('')
const busy = ref(false)
const failure = ref('')
const tab = ref('feedback')
const { data, error, retry } = useLoad(async signal => {
  const get = <T,>(url: string) => request<T>(url, 'GET', undefined, signal)
  while (!signal.aborted) {
    const entry = await get<HistoryRow>(path + '/status')
    phase.value = statuses[entry.status]
    if (terminal(entry.status)) break
    await new Promise(resolve => setTimeout(resolve, 1100))
  }
  signal.throwIfAborted()
  const report = await get<Report>(path)
  const [submission, judge, dimensions, rules, dictionary] = await Promise.all([
    get<Submission>('/submissions/' + report.submissionId),
    report.judgeId ? get<Judge>('/judge-results/' + report.judgeId) : null,
    get<Dimension[]>(path + '/dimensions'),
    get<Standards>('/evaluation-standards'),
    get<Dictionary>('/error-categories'),
  ])
  return { report, submission, judge, dimensions, rules, dictionary }
})
const report = computed(() => data.value?.report)
const tags = computed(() => {
  const r = report.value
  if (!r) return []
  return r.primaryError ? [r.primaryError, ...r.secondaryErrors] : r.secondaryErrors
})
const sources: Record<string, string> = { RULE:'规则', HYBRID:'规则与模型', LLM:'模型' }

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
  <div class="stack">
    <div class="between">
      <RouterLink class="back" to="/evaluations"><ArrowLeft />评测历史</RouterLink>
      <RouterLink v-if="report" class="row" :to="{ path:'/evaluations', query:{submissionId:report.submissionId} }">
        <History :size="16" />本次提交的全部评测
      </RouterLink>
    </div>
    <LoadState v-if="!data || !report" :error="error" :label="phase ? phase + ' · 正在获取评测报告…' : undefined" @retry="retry" />
    <template v-else>
      <div class="between">
        <div>
          <div class="row">
            <h1>{{ data.submission.problem.title }}</h1>
            <VerdictBadge :verdict="report.verdict" />
            <span class="badge" :class="report.status === 'COMPLETED' ? 'good' : 'warn'">{{ statuses[report.status] }}</span>
            <span v-if="simulated(report)" class="badge warn">模拟评测</span>
          </div>
          <p class="muted">评测 #{{ report.evaluationId }} · 提交 #{{ report.submissionId }} · 学生 #{{ data.submission.studentId }} · {{ dateTime(report.createdAt) }}</p>
        </div>
        <button v-if="teacher && report.judgeId && report.verdict !== 'SYSTEM_ERROR'" class="primary" :disabled="busy" @click="repeat"><RefreshCw />发起复评</button>
        <RouterLink v-if="!teacher" class="button" :to="{path:'/problems/'+data.submission.problem.id,query:{from:report.submissionId}}">继续修改</RouterLink>
      </div>
      <p v-if="failure" class="alert" role="alert">{{ failure }}</p>
      <p v-if="report.status === 'FAILED'" class="alert" role="alert">系统未完成评测，未计入学生错误。{{ report.failure }}</p>
      <p v-else-if="report.status === 'PARTIAL'" class="notice">{{ report.failure }}。本轮无有效总分。</p>
      <p v-if="report.verdict === 'CE'" class="notice">编译失败，未执行测试，不计数值成绩。请根据编译信息和诊断修改代码。</p>
      <ScorePanel v-if="data.dimensions.length" :report="report" :rows="data.dimensions" :rules="data.rules" />
      <section class="panel">
        <div class="tabs">
          <button v-for="(name,key) in {feedback:'诊断与反馈',tests:'测试详情',source:'提交源码',snapshot:'题目快照'}"
            :key="key" :class="{active:tab === key}" @click="tab = key">{{ name }}</button>
        </div>
        <div class="stack pad">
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
                  <h3>{{ data.dictionary.categories[tag.category]?.name || tag.category }} · {{ data.dictionary.categories[tag.category]?.subtypes[tag.subtype] || tag.subtype }}</h3>
                </template>
                <span v-if="tag.location" class="badge blue">第 {{ tag.location.startLine }}{{ tag.location.startLine === tag.location.endLine ? '' : '–'+tag.location.endLine }} 行</span>
              </div>
              <p>{{ tag.reason }}</p>
              <pre v-if="tag.evidence.length">{{ tag.evidence.join('\n') }}</pre>
              <p><strong>修改建议</strong>　{{ tag.suggestion }}</p>
              <p class="muted">来源 · {{ sources[tag.source] ?? tag.source }}
                <template v-if="tag.confidence != null">　模型自评置信度 {{ tag.confidence }}</template>
              </p>
            </article>
            <div v-if="report.feedback" class="teaching">
              <h3>教学反馈</h3>
              <p>{{ report.feedback.summary }}</p>
              <div v-if="report.feedback.strengths.length"><b>做得好的地方</b>
                <ul><li v-for="(line,i) in report.feedback.strengths" :key="i">{{ line }}</li></ul>
              </div>
              <div v-if="report.feedback.improvements.length"><b>改进方向</b>
                <ul><li v-for="(line,i) in report.feedback.improvements" :key="i">{{ line }}</li></ul>
              </div>
            </div>
          </template>
          <template v-else-if="tab === 'tests'">
            <TestResults v-if="report.judgeId" :judge-id="report.judgeId" />
            <p v-else>本轮没有判题记录</p>
          </template>
          <template v-else-if="tab === 'source'">
            <h3>提交 #{{ report.submissionId }} · C++17 · {{ dateTime(data.submission.createdAt) }}</h3>
            <CodeEditor readonly :model-value="data.submission.sourceCode" label="提交源码" />
          </template>
          <template v-else>
            <h3>题目 #{{ data.submission.problem.id }} · 提交时版本 {{ data.submission.problem.revision }}</h3>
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
      <div class="muted row">
        <span>{{ report.strategy }}</span> · 判题 {{ report.judgeMode }} · 模型 {{ report.llmMode }} · 规则 {{ report.ruleVersion }} · 提示词 {{ report.promptVersion }}
        <span v-if="data.judge">· 判题 #{{ report.judgeId }} · {{ data.judge.environment }}</span>
      </div>
    </template>
  </div>
</template>

<style scoped>
h1 { font-size:26px }
p,pre,.teaching > div { margin-top:10px }
.diagnosis { padding:0 0 18px; border-bottom:1px solid var(--line) }
.diagnosis .muted { font-size:12px }
.teaching { background:#f1f6ff; border-radius:10px; padding:18px 22px }
.teaching h3 { color:#2546ad }
.muted { overflow-wrap:anywhere }
</style>
