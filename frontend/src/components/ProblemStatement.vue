<script setup lang="ts">
import { Clock3, Cpu } from '@lucide/vue'
import { difficulties, kindName } from '../format'
import type { CaseInput, ProblemInput } from '../types'

// The caller supplies public samples only, in student display order.
defineProps<{
  problem: ProblemInput
  samples: Pick<CaseInput, 'kind' | 'inputData' | 'expectedOutput'>[]
}>()
</script>

<template>
  <div class="row">
    <h1>{{ problem.title?.trim() ? problem.title : '未填写题目名称' }}</h1>
    <span class="badge blue">{{ difficulties[problem.difficulty] ?? problem.difficulty }}</span>
  </div>
  <slot />
  <div class="row muted">
    <Clock3 :size="15"/>{{ problem.timeLimitMs || '—' }} ms
    <Cpu :size="15"/>{{ problem.memoryMb || '—' }} MB
  </div>
  <div v-for="(label,key) in { description:'题目描述', inputSpec:'输入格式', outputSpec:'输出格式' }" :key="key">
    <h3>{{ label }}</h3>
    <p class="prose">{{ problem[key]?.trim() ? problem[key] : '尚未填写' }}</p>
  </div>
  <h3>公开样例</h3>
  <p v-if="!samples.length" class="muted">本题未设置公开样例</p>
  <div v-for="(item,index) in samples" :key="index" class="sample">
    <p class="muted">{{ kindName(item.kind) }}用例</p>
    <div class="fields">
      <div>输入<pre>{{ item.inputData }}</pre></div>
      <div>预期输出<pre>{{ item.expectedOutput }}</pre></div>
    </div>
  </div>
</template>

<style scoped>
h3 { display:flex; align-items:center; gap:9px }
h3:before { content:""; width:4px; height:15px; background:linear-gradient(#46ccaf,#078c7d); border-radius:5px }
h3 + p,pre { margin-top:8px }
.sample { color:var(--subink); font-size:13px }
.sample .fields { margin-top:12px }
</style>
