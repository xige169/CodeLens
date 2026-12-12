<script setup lang="ts">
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
</script>

<template>
  <LoadState v-if="!data" :error="error" @retry="retry" />
  <div v-else class="stack">
    <div class="row"><h1>评分标准</h1><span class="badge blue">版本 {{ data.rules.version }}</span></div>
    <section class="panel pad stack">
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
      <h2>错误分类 · 版本 {{ data.dictionary.version }}</h2>
      <p class="muted">每份报告区分主错误、附加错误和潜在问题。模型自评置信度仅供参考。</p>
      <details v-for="(group,category) in data.dictionary.categories" :key="category">
        <summary>{{ group.name }} <small>{{ category }}</small></summary>
        <div>
          <div v-for="(name,key) in group.subtypes" :key="key" class="between">
            <span>{{ name }}</span><code>{{ key }}</code>
          </div>
        </div>
      </details>
    </section>
  </div>
</template>

<style scoped>
.weights { display:flex; overflow:hidden; border-radius:8px; font-size:13px; font-weight:700; text-align:center; color:white }
.weights span { padding:10px 0; background:var(--blue) }
.weights span:nth-child(2) { background:#07815f }
.weights span:nth-child(3) { background:#7351cc }
.weights span:nth-child(4) { background:#af6104 }
.criterion { display:flex; flex-wrap:wrap; gap:6px 24px }
.criterion h3 { width:160px }
.criterion p { flex:1 1 60%; color:#4f607f }
.between { padding:10px 6px; border-top:1px solid var(--line); gap:4px }
code { color:var(--muted); overflow-wrap:anywhere }
</style>
