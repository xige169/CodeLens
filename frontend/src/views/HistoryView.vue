<script setup lang="ts">
import { computed, reactive, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { Files, RefreshCw, Search, SlidersHorizontal } from '@lucide/vue'
import { query, request, teacher, useLoad } from '../api'
import { dateTime, simulated, statuses, verdicts } from '../format'
import type { Dictionary, HistoryRow, Page } from '../types'
import PagerBar from '../components/PagerBar.vue'
import LoadState from '../components/LoadState.vue'
import VerdictBadge from '../components/VerdictBadge.vue'

const route = useRoute()
const router = useRouter()
const submissions = route.path === '/submissions'
const fields = ['problemId','submissionId','status','verdict','scoreValid','errorCategory','startTime','endTime']
if (teacher.value) fields.push('studentId')
const applied = Object.fromEntries(fields.map(key => [key,String(route.query[key] || '')]))
const filters = reactive({ ...applied })
const advanced = ref(!!(applied.scoreValid || applied.errorCategory || applied.startTime || applied.endTime))
const invalid = computed(() => filters.startTime && filters.endTime && filters.startTime >= filters.endTime)
const page = Number(route.query.page) || 1
const path = route.path
const { data, error, retry } = useLoad(async signal => {
  const [list, dictionary] = await Promise.all([
    request<Page<HistoryRow>>(path + query({ ...applied, page, pageSize: 15 }), 'GET', undefined, signal),
    request<Dictionary>('/error-categories', 'GET', undefined, signal),
  ])
  return { list, dictionary }
})

function navigate(page = 1, values = applied) {
  const params = Object.fromEntries(Object.entries(values).filter(([,value]) => value !== ''))
  const target = { path, query: { ...params, page } }
  if (router.resolve(target).fullPath === route.fullPath) retry()
  else router.push(target)
}

function reset() {
  for (const key of fields) filters[key] = ''
  advanced.value = false
  router.push(path)
}
</script>

<template>
  <div class="stack">
    <div class="between">
      <div>
        <h1>{{ submissions ? '提交记录' : '评测历史' }}</h1>
        <p class="muted">{{ teacher ? '全部学生' : '我的记录' }} · {{ submissions ? '每次提交显示最新一轮评测结果' : '每轮评测独立保留，包含教师发起的复评' }}</p>
      </div>
      <button @click="retry"><RefreshCw />刷新</button>
    </div>
    <section class="panel">
      <form class="panel-head stack" @submit.prevent="!invalid && navigate(1,filters)">
        <div class="filter">
          <label>题目编号<input v-model="filters.problemId" type="number" min="1" placeholder="全部题目"></label>
          <label v-if="teacher">学生编号<input v-model="filters.studentId" type="number" min="1" placeholder="全部学生"></label>
          <label>提交编号<input v-model="filters.submissionId" type="number" min="1" placeholder="全部提交"></label>
          <label>评测状态<select v-model="filters.status">
            <option value="">全部状态</option>
            <option v-for="(name, key) in statuses" :key="key" :value="key">{{ name }}</option>
          </select></label>
          <label>执行结果<select v-model="filters.verdict">
            <option value="">全部结果</option>
            <option v-for="(name, key) in verdicts" :key="key" :value="key" :disabled="key==='NOT_RUN'">{{ key }} · {{ name }}</option>
          </select></label>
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
          <button class="link" type="button" :aria-expanded="advanced" @click="advanced = !advanced"><SlidersHorizontal />{{ advanced ? '收起筛选' : '更多筛选' }}</button>
          <div class="row">
            <button type="button" @click="reset">重置</button>
            <button class="primary" :disabled="!!invalid"><Search />查询</button>
          </div>
        </div>
      </form>
      <LoadState v-if="!data" :error="error" @retry="retry" />
      <template v-else>
        <div v-if="!data.list.items.length" class="empty">
          <Files :size="32" />
          <h2>暂无符合条件的记录</h2>
          <RouterLink v-if="!teacher" to="/problems">前往练习题库</RouterLink>
        </div>
        <div v-else class="scroll">
          <table>
            <thead><tr>
              <th>{{ submissions ? '提交' : '评测' }}</th><th v-if="!submissions">提交</th>
              <th>题目</th><th v-if="teacher">学生</th><th>执行结果</th><th>得分</th><th>状态</th>
              <th>来源</th><th>{{ submissions ? '提交' : '评测' }}时间</th><th>详情</th>
            </tr></thead>
            <tbody>
              <tr v-for="row in data.list.items" :key="row.id">
                <td :data-label="submissions ? '提交' : '评测'">#{{ row.id }}</td>
                <td v-if="!submissions" data-label="提交">#{{ row.submissionId }}</td>
                <td data-label="题目">#{{ row.problemId }}</td>
                <td v-if="teacher" data-label="学生">#{{ row.studentId }}</td>
                <td><VerdictBadge :verdict="row.verdict" /></td>
                <td data-label="得分"><strong>{{ row.scoreValid ? row.totalScore : '—' }}</strong></td>
                <td>{{ statuses[row.status] }}</td>
                <td><span class="badge" :class="{warn:simulated(row)}">{{ simulated(row) ? '模拟' : '真实' }}</span></td>
                <td class="muted time">{{ dateTime(row.createdAt) }}</td>
                <td class="detail"><RouterLink :to="'/evaluations/'+ (row.evaluationId ?? row.id)">查看报告</RouterLink></td>
              </tr>
            </tbody>
          </table>
        </div>
        <PagerBar v-bind="data.list" @change="navigate" />
      </template>
    </section>
  </div>
</template>

<style scoped>
h1 + p { margin-top:6px }
.filter { display:grid; grid-template-columns:repeat(auto-fit,minmax(155px,1fr)); gap:16px }
.more { grid-template-columns:repeat(auto-fit,minmax(220px,1fr)) }
th,td { padding:14px }
th:first-child,td:first-child { padding-left:24px }
@media(max-width:970px) {
  table,tbody { display:block }
  thead { display:none }
  tr { display:grid; grid-template-columns:1fr 1fr; gap:10px; padding:18px; border-bottom:1px solid var(--line) }
  td,td:first-child { padding:0; border:0 }
  td:nth-child(even),td.detail { text-align:right }
  td::before { content:attr(data-label); color:var(--muted); font-size:13px; margin-right:6px }
  td:not([data-label])::before { display:none }
  td.time { grid-column:1; text-align:left }
  td.detail { grid-column:2 }
}
@media(max-width:600px) {
  .filter { grid-template-columns:1fr 1fr; gap:12px }
  .more { grid-template-columns:1fr }
}
</style>
