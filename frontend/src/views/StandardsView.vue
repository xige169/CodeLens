<script setup lang="ts">
import { ref, computed } from 'vue'
import { Search } from '@lucide/vue'
import { request, useLoad } from '../api'
import { dimensions } from '../format'
import type { Dictionary, Standards } from '../types'
import FieldTitle from '../components/FieldTitle.vue'
import LoadState from '../components/LoadState.vue'

const { data, error, retry } = useLoad(async signal => {
  const [rules, dictionary] = await Promise.all([
    request<Standards>('/evaluation-standards', 'GET', undefined, signal),
    request<Dictionary>('/error-categories', 'GET', undefined, signal),
  ])
  return { rules, dictionary }
})
const search = ref('')
const categories = computed(() => Object.entries(data.value?.dictionary.categories ?? {}).filter(([key,group]) =>
  [key, group.name, ...Object.keys(group.subtypes), ...Object.values(group.subtypes)]
    .some(value => value.toLowerCase().includes(search.value.trim().toLowerCase()))))
</script>

<template>
  <LoadState v-if="!data" :error="error" @retry="retry" />
  <div v-else class="stack standards">
    <FieldTitle item="guide" title="评分标准"/>
    <section class="panel pad stack rubric">
      <h2>成绩构成</h2>
      <div class="weights dimensions">
        <span v-for="(_,key) in dimensions" :key="key" :style="{flex:data.rules.weights[key]}">{{ data.rules.weights[key] }}%</span>
      </div>
      <div v-for="(title,key) in dimensions" :key="key" class="criterion">
        <h3>{{ title }} · {{ data.rules.weights[key] }} 分</h3>
        <p v-if="key==='correctness' || key==='boundary'">规则评分 · {{ data.rules[key] }}</p>
        <p v-else>模型评分 · {{ Object.values(data.rules.metrics).filter(m => m.dimension === key).map(m => m.title+' '+m.max+' 分').join('、') }}</p>
      </div>
      <p class="notice">普通和边界用例按各自通过率独立计分。编译失败时{{ data.rules.compileFailure }}。错误诊断独立展示，不额外扣分。</p>
    </section>
    <section class="panel stack pad">
      <div class="between">
        <h2>错误分类</h2>
        <label class="field-icon"><Search /><input v-model="search" type="search" placeholder="搜索错误名称" aria-label="搜索错误名称"></label>
      </div>
      <p class="muted">每份报告区分主错误、附加错误和潜在问题。模型自评置信度仅供参考。</p>
      <p v-if="!categories.length" class="empty">未找到匹配的错误类型</p>
      <div class="groups">
      <details v-for="[category,group] in categories" :key="category" :open="!!search.trim()">
        <summary>{{ group.name }}<small>{{ Object.keys(group.subtypes).length }}</small></summary>
        <div>
          <div v-for="(name,key) in group.subtypes" :key="key" class="between">
            <span>{{ name }}</span><code>{{ key }}</code>
          </div>
        </div>
      </details>
      </div>
    </section>
  </div>
</template>

<style scoped>
.standards { grid-template-columns:minmax(0,1.15fr) minmax(0,1fr); align-items:start }
.standards > :first-child { grid-column:1/-1 }
.weights { display:flex; border-radius:12px; font:650 14px var(--mono); text-align:center; color:white; gap:3px; overflow:hidden }
.weights span { padding:15px 0; background:var(--dimension); animation:grow .78s var(--ease) both }
@keyframes grow { from { flex-grow:1 } }
.criterion { display:grid; gap:6px }
.criterion h3:before { content:""; display:inline-block; width:10px; height:10px; border-radius:3px; background:var(--dimension); margin-right:10px }
.criterion p { padding-left:20px; color:var(--subink); font-size:14px }
.groups { display:grid; gap:10px }
summary small { float:right; font:13px/22px var(--mono) }
details { transition:background .25s }
details:hover { background:var(--paper) }
@media(max-width:940px) { .standards { grid-template-columns:minmax(0,1fr) } }
@media(max-width:500px) {
  .field-icon { width:100% }
  .weights { font-size:11px }
}
details[open] { border-color:var(--blue); background:var(--card-wash) }
details .between { padding:10px 6px; border-top:1px solid var(--line); gap:4px }
code { color:var(--muted); overflow-wrap:anywhere; font-size:12px }
</style>
