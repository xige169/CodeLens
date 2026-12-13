<script setup lang="ts">
import { computed } from 'vue'
import { request, teacher, useLoad } from '../api'
import { kindName } from '../format'
import type { Trial } from '../types'
import LoadState from './LoadState.vue'
import VerdictBadge from './VerdictBadge.vue'

const props = defineProps<{ judgeId: number, linked: number[] }>()
const { data, error, retry } = useLoad(signal =>
  request<Trial[]>('/judge-results/' + props.judgeId + '/cases', 'GET', undefined, signal))
const shown = computed(() => props.linked.length ? data.value?.filter(row => props.linked.includes(row.caseId)) : data.value)
</script>

<template>
  <LoadState v-if="!data" :error="error" @retry="retry" />
  <div v-else class="stack">
    <p v-if="!teacher" class="muted">仅公开样例展示输入、输出和资源消耗。</p>
    <div v-for="trial in shown" :key="trial.caseId" class="trial" :class="{miss: !['AC','NOT_RUN'].includes(trial.verdict)}">
      <div class="between">
        <div class="row">
          <strong>{{ kindName(trial.kind) }}用例</strong>
          <span class="badge">{{ trial.visible ? '公开' : '隐藏' }}</span>
          <span class="muted">{{ trial.feature }}</span>
        </div>
        <VerdictBadge :verdict="trial.verdict" />
      </div>
      <template v-if="trial.visible || teacher">
        <div class="outputs">
          <div>输入<pre>{{ trial.inputData }}</pre></div>
          <div>预期输出<pre>{{ trial.expectedOutput }}</pre></div>
          <div>实际输出<pre>{{ trial.actualOutput ?? '未输出' }}</pre></div>
        </div>
        <div class="muted row">
          <span v-if="trial.elapsedMs != null">耗时 {{ trial.elapsedMs }} ms</span>
          <span v-if="trial.memoryKb != null">内存 {{ trial.memoryKb }} KB</span>
        </div>
      </template>
    </div>
  </div>
</template>

<style scoped>
.trial { border:1px solid var(--line); border-left:3px solid #40b398; border-radius:13px; padding:17px }
.miss { border-left-color:#e88771 }
.outputs { display:grid; grid-template-columns:repeat(3,minmax(0,1fr)); gap:12px; margin-top:14px; color:var(--muted); font-size:13px }
pre { margin-top:5px; color:var(--ink); min-height:48px }
@media(max-width:650px) { .outputs { grid-template-columns:minmax(0,1fr) } }
</style>
