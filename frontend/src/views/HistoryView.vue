<script setup lang="ts">
import { computed, reactive, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ClipboardList, ArrowUpRight, RefreshCw, Search, SlidersHorizontal } from '@lucide/vue'
import { query, request, teacher, useLoad } from '../api'
import { dateTime, statuses, terminal, verdicts } from '../format'
import type { Dictionary, HistoryRow, Page } from '../types'
import EvaluationModes from '../components/EvaluationModes.vue'
import PagerBar from '../components/PagerBar.vue'
import FieldTitle from '../components/FieldTitle.vue'
import LoadState from '../components/LoadState.vue'
import VerdictBadge from '../components/VerdictBadge.vue'

const route = useRoute()
const router = useRouter()
const submissions = route.path === '/submissions'
const triageAvailable = submissions && teacher.value && !route.query.submissionId
const triage = triageAvailable && route.query.triage === '1'
const buckets = [
  { key: '', label: '全部末次' }, { key: 'HELP', label: '需要辅导' }, { key: 'REVIEW', label: '评测异常' },
  { key: 'ACTIVE', label: '处理中' }, { key: 'PASSED', label: '执行通过' },
]
type HistoryPage = Page<HistoryRow> & { counts?: Record<string, number> }
const fields = ['problemTitle','problemId','submissionId','status','verdict','scoreValid','errorCategory','startTime','endTime']
if (triage) fields.push('bucket')
if (teacher.value) fields.push('studentId','studentName')
const applied = Object.fromEntries(fields.map(key => [key,String(route.query[key] || '')]))
const filters = reactive({ ...applied })
const advanced = ref(!!(applied.scoreValid || applied.errorCategory || applied.startTime || applied.endTime))
const invalid = computed(() => filters.startTime && filters.endTime && filters.startTime >= filters.endTime)
const page = Number(route.query.page) || 1
const path = route.path
const listUrl = (triage ? '/submissions/triage' : path) + query({ ...applied, page, pageSize: 15 })
const updateFailed = ref(false)
const { data, error, retry } = useLoad(async signal => {
  const [list, dictionary] = await Promise.all([
    request<HistoryPage>(listUrl, 'GET', undefined, signal),
    request<Dictionary>('/error-categories', 'GET', undefined, signal),
  ])
  updateFailed.value = false
  return { list, dictionary }
})

watch(data, (value, _, cleanup) => {
  if (!value?.list.counts?.ACTIVE && !value?.list.items.some(row => !terminal(row.status))) return
  const controller = new AbortController()
  const timer = setTimeout(async () => {
    try {
      const list = await request<HistoryPage>(listUrl, 'GET', undefined, controller.signal)
      if (!controller.signal.aborted) data.value = { ...value, list }
    } catch {
      if (!controller.signal.aborted) updateFailed.value = true
    }
  }, 4000)
  cleanup(() => { clearTimeout(timer); controller.abort() })
})

const totals = computed(() => {
  const counts = data.value?.list.counts ?? {}
  const all = Object.values(counts).reduce((sum,n) => sum+n,0)
  return buckets.map(item => ({ ...item, count:item.key ? counts[item.key] : all }))
})

function navigate(page = 1, values = applied) {
  const params = Object.fromEntries(Object.entries(values).map(([k,v]) => [k,v.trim()]).filter(([,v]) => v))
  const target = { path, query: { ...params, triage: triage ? '1' : undefined, page } }
  if (router.resolve(target).fullPath === route.fullPath) retry()
  else router.push(target)
}

function reset() {
  for (const key of fields) filters[key] = ''
  advanced.value = false
  router.push(triage ? { path, query: { triage: '1' } } : path)
}
</script>

<template>
  <div class="stack">
    <div class="between">
      <FieldTitle :item="submissions ? 'clipboard' : 'monitor'" :title="submissions ? '提交记录' : '评测历史'">
        <p class="muted">{{ teacher ? '全部学生' : '我的记录' }} · {{ triage ? '每位学生同一道题、同一版本只显示所选时段内的最后一次提交' : submissions ? '每次提交显示最新一轮评测结果' : '每轮评测独立保留，包含教师发起的复评' }}</p>
      </FieldTitle>
      <div class="actions">
        <RouterLink v-if="triageAvailable" class="button" :class="{ primary: triage }"
          :to="{path, query: { ...route.query, triage: triage ? undefined : '1', bucket: undefined, page: undefined }}">
          <ClipboardList :size="17"/>{{ triage ? '返回全部提交' : '教学跟进' }}
        </RouterLink>
        <button @click="retry"><RefreshCw />刷新</button>
      </div>
    </div>
    <section v-if="triage && data?.list.counts" class="panel follow" aria-label="教学跟进">
      <div class="between"><h2>教学跟进</h2><small>先取末次提交，再按条件筛选 · 数量跨所有分页</small></div>
      <div class="buckets">
        <button v-for="item in totals" :key="item.key" :class="item.key"
          :aria-pressed="applied.bucket === item.key" :disabled="!!invalid"
          @click="navigate(1, { ...filters, bucket: item.key })">
          <span>{{ item.label }}</span>
          <strong>{{ item.count }}</strong>
          <i aria-hidden="true"><i :style="{transform:'scaleX('+(totals[0].count ? item.count/totals[0].count : 0)+')'}"/></i>
        </button>
      </div>
      <p class="muted">“需要辅导”仅统计评测完成但执行未通过的提交；部分完成或评测失败单列为异常。执行通过不等于满分。</p>
    </section>
    <section class="panel">
      <form class="panel-head stack" @submit.prevent="!invalid && navigate(1,filters)">
        <div class="filter">
          <span class="field-icon"><Search/>
            <input v-model="filters.problemTitle" type="search" aria-label="搜索题目" placeholder="搜索题目名称" maxlength="200">
          </span>
          <input v-if="teacher" v-model="filters.studentName" type="search" aria-label="学生用户名" placeholder="学生用户名" maxlength="64">
          <select aria-label="评测状态" v-model="filters.status">
            <option value="">全部状态</option>
            <option v-for="(name, key) in statuses" :key="key" :value="key">{{ name }}</option>
          </select>
          <select aria-label="执行结果" v-model="filters.verdict">
            <option value="">全部结果</option>
            <option v-for="(name, key) in verdicts" :key="key" :value="key" :disabled="key==='NOT_RUN'">{{ name }}</option>
          </select>
          <button class="primary" :disabled="!!invalid">查询</button>
        </div>
        <div v-show="advanced" class="filter more">
          <label>评分有效性<select v-model="filters.scoreValid">
            <option value="">不限</option><option value="true">有有效评分</option><option value="false">无有效评分</option>
          </select></label>
          <label>已确认的错误类型<select v-model="filters.errorCategory">
            <option value="">全部类型</option>
            <option v-for="(item,key) in data?.dictionary.categories" :key="key" :value="key">{{ item.name }}</option>
          </select></label>
          <label>开始时间<input v-model="filters.startTime" type="datetime-local"></label>
          <label>结束时间（不含）<input v-model="filters.endTime" type="datetime-local"></label>
        </div>
        <p v-if="invalid" class="alert">结束时间须晚于开始时间</p>
        <div class="between">
          <div class="row">
            <button class="link" type="button" :aria-expanded="advanced" @click="advanced = !advanced"><SlidersHorizontal />{{ advanced ? '收起筛选' : '更多筛选' }}</button>
            <span v-if="applied.submissionId" class="badge blue">同一次提交</span>
            <span v-else-if="applied.problemId" class="badge blue">{{ data?.list.items[0]?.problemTitle || '当前题目' }}</span>
            <span v-if="applied.studentId" class="badge blue">{{ data?.list.items[0]?.studentName || '指定学生' }}</span>
            <button v-if="Object.values(filters).some(Boolean) || Object.values(applied).some(Boolean)" type="button" class="link reset" @click="reset">清除筛选</button>
          </div>
          <span v-if="data" class="muted">共 {{ data.list.total }} 条{{ submissions ? '提交' : '评测' }}</span>
        </div>
      </form>
      <p v-if="updateFailed" class="notice" role="alert">记录更新失败，请点击刷新。</p>
      <LoadState v-if="!data" :error="error" @retry="retry" />
      <template v-else>
        <div v-if="!data.list.items.length" class="empty">
          <img src="/logo.svg" width="54" alt="">
          <h2>暂无符合条件的记录</h2>
          <RouterLink v-if="!teacher" to="/problems">前往练习题库</RouterLink>
        </div>
        <div v-else class="scroll">
          <table>
            <thead><tr>
              <th>题目</th><th v-if="teacher">学生</th><th>执行结果</th><th>得分</th><th>状态</th>
              <th>评测配置</th><th>{{ submissions ? '提交' : '评测' }}时间</th><th>详情</th>
            </tr></thead>
            <tbody>
              <tr v-for="row in data.list.items" :key="row.id">
                <td class="subject"><RouterLink :to="'/evaluations/'+ (row.evaluationId ?? row.id)">{{ row.problemTitle }}</RouterLink>
                  <small v-if="triage" class="revision">v{{ row.revision }}</small>
                </td>
                <td v-if="teacher" class="author">
                  <span class="avatar">{{ row.studentName?.slice(0,1).toUpperCase() }}</span>{{ row.studentName }}
                </td>
                <td class="verdict"><VerdictBadge :verdict="row.verdict" /></td>
                <td class="points"><strong :key="row.totalScore ?? 'missing'">{{ row.scoreValid ? row.totalScore : '—' }}</strong></td>
                <td class="state"><span :key="row.status" class="dot" :class="row.status"/>{{ statuses[row.status] }}</td>
                <td class="source"><EvaluationModes :modes="row" /></td>
                <td class="muted time" :title="dateTime(row.createdAt)">{{ dateTime(row.createdAt) }}</td>
                <td class="detail">
                  <RouterLink v-if="triage" :to="{ path, query: { studentId: row.studentId, problemId: row.problemId } }"
                    class="attempts" :aria-label="row.studentName + ' 的同题历次提交'">同题历次</RouterLink>
                  <RouterLink :to="'/evaluations/'+ (row.evaluationId ?? row.id)">查看报告<ArrowUpRight :size="15" /></RouterLink></td>
              </tr>
            </tbody>
          </table>
        </div>
        <PagerBar v-if="data.list.total > data.list.pageSize || page > 1" v-bind="data.list" @change="navigate" />
      </template>
    </section>
  </div>
</template>

<style scoped>
.actions { display:flex; gap:8px; white-space:nowrap; align-items:center }
.follow { padding:20px 24px }
.follow h2 { font-size:16px }
.buckets { display:grid; grid-template-columns:repeat(5,minmax(0,1fr)); gap:10px; margin:14px 0 10px }
.buckets button { padding:12px; display:grid; grid-template-columns:1fr auto; text-align:left; gap:6px; border-color:transparent; background:var(--paper) }
.buckets button > i { grid-column:1/-1; width:100%; background:var(--edge); border-radius:8px; height:6px }
.buckets i i { background:var(--bucket,var(--blue)); transform-origin:left; display:block; height:100%; border-radius:inherit; animation:grow .6s var(--ease) both }
.buckets .HELP { --bucket:#de9830 }
.buckets .REVIEW { --bucket:#dc6355 }
.buckets .ACTIVE { --bucket:#468fc8 }
.buckets .PASSED { --bucket:#22a880 }
@keyframes grow { from { transform:scaleX(0) } }
.buckets strong { font-size:23px }
.buckets .HELP strong { color:var(--amber) }
.buckets .REVIEW strong { color:var(--red) }
.buckets .PASSED strong { color:var(--green) }
.buckets button[aria-pressed=true] { border-color:var(--blue); background:var(--tint); color:var(--blue); box-shadow:inset 0 0 0 1px var(--blue) }
.revision { display:inline-block; margin-left:5px; font-size:11px }
.detail .attempts { color:var(--muted); font-size:12px; margin-right:10px }
@media(max-width:1180px) {
  .detail .attempts { display:block; margin:0 0 4px }
  .buckets button { padding:9px }
}
@media(max-width:690px) {
  .actions { white-space:nowrap }
  .actions a,.actions button { min-height:36px; padding:6px 9px; font-size:13px }
  .follow { padding:14px }
  .buckets { grid-template-columns:repeat(2,minmax(0,1fr)); gap:7px }
  .buckets button { padding:6px 12px }
  .buckets button:first-child { grid-column:1/-1 }
  .buckets strong { font-size:19px }
  .buckets button { font-size:13px; padding-inline:7px }
  .detail .attempts { margin-bottom:5px }
}
.actions button:hover svg { transform:rotate(120deg) }
.actions button svg { transition:transform .4s var(--ease) }
.more { animation:enter .3s var(--ease) }
.points strong { display:inline-block; font-family:var(--mono); animation:enter .36s var(--ease) }
.buckets button[aria-pressed=true] strong { animation:enter .36s var(--ease) }

.panel { overflow:hidden }
.panel-head { gap:16px }
.filter { display:flex; gap:12px }
.filter > * { min-width:0; flex:1 }
.filter > .field-icon { flex:1.8 }
.filter > button { flex:0 0 auto; min-width:80px }
.filter input[type=search] { min-width:0 }
.more { display:grid; grid-template-columns:repeat(auto-fit,minmax(192px,1fr)) }
.reset { color:var(--muted); font-weight:500 }
th,td { font-size:13px; padding:15px 10px }
th { padding-block:12px }
th:first-child,td:first-child { padding-left:24px }
th:last-child,td:last-child { padding-right:24px; text-align:right }
.subject a { color:var(--ink); font-size:14px; font-weight:700; white-space:normal; overflow-wrap:anywhere }
.subject a:hover { color:var(--blue) }
.subject,.author { max-width:14vw; overflow-wrap:anywhere; white-space:normal }
.author .avatar { width:26px; height:26px; font-size:12px; margin-right:8px; vertical-align:middle; background:#eaf4f4 }
.source .modes { display:grid; justify-items:start; gap:3px }
.points strong { font-size:17px; font-weight:800 }
.dot { display:inline-block; width:7px; height:7px; border-radius:50%; margin-right:7px; background:#3982b8 }
.dot:not(.COMPLETED,.PARTIAL,.FAILED) { animation:working 1.8s infinite }
@keyframes working { 50% { box-shadow:0 0 0 4px #3982b82e } }
.dot.COMPLETED { background:#18af8d }
.dot.FAILED { background:#dc5867 }
.dot.PARTIAL { background:#e9a441 }
.detail a { display:inline-flex; align-items:center; gap:4px }
tr:last-child td { border:0 }
@media(max-width:1180px) {
  .time { white-space:normal; width:104px; line-height:1.45 }
}
@media(max-width:990px) {
  table,tbody { display:block }
  thead { display:none }
  tr { display:grid; grid-template-columns:1fr auto auto; gap:10px; padding:18px; align-items:center; border-bottom:1px solid var(--line) }
  td,td:first-child,td:last-child { padding:0; border:0 }
  .subject,.author { max-width:100% }
  .subject { grid-column:1/3 }
  .author { grid-column:1; grid-row:2 }
  .points { grid-row:1; grid-column:3; text-align:right }
  .points strong { font-size:20px }
  .verdict { grid-column:2; justify-self:end }
  .state { grid-column:3; justify-self:end }
  .source { grid-column:2; grid-row:3; justify-self:end }
  .time { grid-column:1; grid-row:3; width:auto; font-size:12px }
  .detail { grid-column:3; grid-row:3 }
}
@media(max-width:690px) {
  .filter { display:grid; grid-template-columns:repeat(2,minmax(0,1fr)); gap:9px }
  .filter .field-icon,.filter > input[type=search] { grid-column:1/-1 }
  .filter button { grid-column:1/-1 }
  .more { grid-template-columns:minmax(0,1fr) }
  .stack > .between { align-items:start; gap:10px; flex-wrap:wrap }
  .stack > .between > button { flex:none; padding:7px 10px }
  .author .avatar { display:none }
  .verdict { justify-self:start }
  tr:not(:has(.author)) .verdict { grid-column:1; grid-row:2 }
  .panel-head { gap:12px }
  .panel-head .between { gap:6px }
  tr { padding:15px; gap:9px 6px }
  .time { font-size:11px }
  .source { grid-column:1/-1; grid-row:3; justify-self:start }
  .source .modes { display:flex }
  .time { grid-row:4; grid-column:1/3 }
  .detail { grid-row:4 }
}
</style>
