<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { ArrowUpRight, ArrowRight } from '@lucide/vue'
import { message, query, request, useLoad } from '../api'
import { dateTime, simulated, statuses, verdicts } from '../format'
import { sourceDiff } from '../sourceDiff'
import type { HistoryRow, Page, Submission } from '../types'
import LoadState from './LoadState.vue'

const props = defineProps<{ current: Submission }>()
const { data, error, retry } = useLoad(async signal => {
  const { problem, studentId, createdAt, id } = props.current
  const page = await request<Page<HistoryRow>>('/submissions' + query({
    problemId: problem.id, studentId, endTime: createdAt, pageSize: 100,
  }), 'GET', undefined, signal)
  return page.items.filter(row => row.id < id && row.studentId === studentId &&
    row.problemId === problem.id && row.revision === problem.revision)
})

const selection = ref<number>()
const selected = computed(() => data.value?.find(row => row.id === selection.value) ?? data.value?.[0])
const prior = ref<string>()
const failure = ref('')
const attempt = ref(0)
const changesOnly = ref(false)
watch([selected, attempt], async ([row], _, cleanup) => {
  prior.value = undefined
  failure.value = ''
  if (!row) return
  const controller = new AbortController()
  cleanup(() => controller.abort())
  try {
    const result = await request<Submission>('/submissions/' + row.id, 'GET', undefined, controller.signal)
    if (controller.signal.aborted) return
    if (result.id !== row.id || result.studentId !== row.studentId || result.problem.id !== row.problemId ||
        result.problem.revision !== row.revision) throw new Error('历史记录与当前提交不匹配，无法对比。')
    prior.value = result.sourceCode
  } catch (e) {
    if (!controller.signal.aborted) failure.value = message(e)
  }
})
const diff = computed(() => prior.value === undefined ? null : sourceDiff(prior.value, props.current.sourceCode))
const changes = computed(() => diff.value?.filter(line => !line.previous || !line.current) ?? [])
const added = computed(() => changes.value.filter(line => !line.previous).length)
</script>

<template>
  <LoadState v-if="!data" :error="error" label="正在读取提交记录" @retry="retry"/>
  <p v-else-if="!selected" class="muted">此前最近 100 次同题提交中，没有相同题面版本的源码可供对比。</p>
  <section v-else class="stack comparison" aria-label="源码对比">
    <div class="between">
      <div class="row pick">
        <select @change="selection=Number(($event.target as HTMLSelectElement).value)" aria-label="选择历史提交" :value="selected.id">
          <option v-for="(row,index) in data" :key="row.id" :value="row.id">
            前 {{ index + 1 }} 次 · {{ dateTime(row.createdAt) }} · {{ simulated(row) ? '模拟 · ' : '' }}{{ row.verdict ? verdicts[row.verdict] : statuses[row.status] }}
          </option>
        </select>
        <ArrowRight :size="16"/>本次提交
      </div>
      <RouterLink v-if="selected.evaluationId" class="row" :to="'/evaluations/'+selected.evaluationId">
        历史报告<ArrowUpRight :size="15"/>
      </RouterLink>
    </div>
    <div v-if="failure" class="alert between" role="alert">{{ failure }}<button @click="attempt++">重试</button></div>
    <p v-else-if="prior === undefined" role="status">正在读取历史源码…</p>
    <p v-else-if="!diff" class="notice">两份源码合计超过 2,000 行，请分别打开历史报告和本次源码查看。</p>
    <p v-else-if="!changes.length" role="status">两次提交的源码相同（忽略换行格式差异）。</p>
    <template v-else>
      <div class="between stats">
        <div class="row" role="status">
          <b class="added">+ 新增 {{ added }} 行</b>
          <b class="removed">− 删除 {{ changes.length - added }} 行</b>
        </div>
        <label class="row"><input type="checkbox" v-model="changesOnly">只看改动</label>
      </div>
      <div :key="selected.id + ':' + changesOnly" tabindex="0" role="region" aria-label="源码差异，左列为历史行号，右列为本次行号" class="diff">
        <div class="line legend"><span>历史</span><span>本次</span><span></span><span>C++17</span></div>
        <div v-for="(line,i) in changesOnly ? changes : diff" :key="i" class="line"
          :class="{ add: !line.previous, remove: !line.current }">
          <span>{{ line.previous }}</span><span>{{ line.current }}</span>
          <b>{{ !line.previous ? '+' : !line.current ? '−' : '' }}</b><code>{{ line.text }}</code>
        </div>
      </div>
    </template>
  </section>
</template>

<style scoped>
.comparison { gap:14px }
.pick { min-width:0; max-width:100%; font-weight:650 }
.pick select { font-size:13px }
.stats,.legend { font-size:13px }
.stats label { cursor:pointer; gap:6px }
.added { color:var(--green) }
.removed { color:var(--red) }
.diff { max-height:55vh; overflow:auto; border:1px solid var(--line); border-radius:12px }
.line { display:grid; grid-template-columns:3.3em 3.3em 1.8em minmax(0,1fr); font:13px/1.95 var(--mono); padding-right:10px }
.line > span:nth-child(-n+2) { color:var(--muted); text-align:center; user-select:none; border-right:1px solid var(--line) }
.line b { text-align:center; user-select:none }
code { white-space:pre-wrap; overflow-wrap:anywhere; tab-size:4 }
.legend { background:var(--paper); position:sticky; top:0; font-family:inherit; line-height:2.6; font-weight:600; color:var(--muted); border-bottom:1px solid var(--line) }
.add { background:color-mix(in srgb,var(--green) 10%,transparent) }
.remove { background:color-mix(in srgb,var(--red) 10%,transparent) }
.add b { color:var(--green) }
.remove b { color:var(--red) }
@media(max-width:600px) {
  .line { grid-template-columns:2.9em 2.9em 1.4em minmax(0,1fr); font-size:12px; padding-right:6px }
  code { font-size:12px }
  .pick select { width:100% }
  .pick svg { display:none }
}
</style>
