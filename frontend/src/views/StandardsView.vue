<script setup lang="ts">
import { ref, computed } from 'vue'
import { Search } from '@lucide/vue'
import { request, useLoad } from '../api'
import { dimensions } from '../format'
import type { Dictionary, Standards } from '../types'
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
  <div v-else class="stack">
    <h1>评分标准</h1>
    <section class="panel pad stack">
      <h2>成绩构成</h2>
      <div class="weights">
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
        <summary>{{ group.name }}</summary>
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
.weights { display:flex; overflow:hidden; border-radius:11px; font-size:14px; font-weight:700; text-align:center; color:white; gap:3px }
.weights span { padding:13px 0; background:linear-gradient(110deg,#068975,#147b71); animation:grow .65s ease-out }
@keyframes grow { from { flex-basis:0; flex-grow:1 } }
.weights span:nth-child(2) { background:#3074b4 }
.weights span:nth-child(3) { background:#7159b7 }
.weights span:nth-child(4) { background:#ae601c }
.criterion { display:flex; flex-wrap:wrap; gap:6px 24px; align-items:baseline }
.criterion h3 { width:182px }
.criterion h3:before { content:""; display:inline-block; width:9px; height:9px; border-radius:50%; background:var(--blue); margin-right:10px }
.criterion:nth-child(4) h3:before { background:#3074b4 }
.criterion:nth-child(5) h3:before { background:#7159b7 }
.criterion:nth-child(6) h3:before { background:#ae601c }
.criterion p { flex:1 1 60%; color:var(--subink) }
.groups { display:grid; grid-template-columns:repeat(auto-fit,minmax(min(100%,360px),1fr)); gap:12px; align-items:start }
details[open] { border-color:var(--blue); background:var(--card-wash) }
details .between { padding:10px 6px; border-top:1px solid var(--line); gap:4px }
code { color:var(--muted); overflow-wrap:anywhere; font-size:12px }
</style>
