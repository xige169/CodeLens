<script setup lang="ts">
import { Clock3, Cpu } from '@lucide/vue'
import type { Problem, TestCase } from '../types'
import { request, useLoad } from '../api'
import LoadState from './LoadState.vue'

const props = defineProps<{ id:number }>()
const { data, error, retry } = useLoad(async signal => {
  const path = '/problems/' + props.id
  const [problem, samples] = await Promise.all([
    request<Problem>(path, 'GET', undefined, signal),
    request<TestCase[]>(path + '/samples', 'GET', undefined, signal),
  ])
  return { problem, sample:samples[0] }
})
</script>

<template>
  <section class="peek" aria-label="题面速览">
    <LoadState v-if="!data" :error="error" @retry="retry"/>
    <template v-else>
      <div class="row muted"><Clock3 :size="14"/>{{ data.problem.timeLimitMs }} ms <Cpu :size="14"/>{{ data.problem.memoryMb }} MB</div>
      <p class="prose">{{ data.problem.description }}</p>
      <div class="fields">
        <div><b>输入格式</b><p class="prose">{{ data.problem.inputSpec }}</p></div>
        <div><b>输出格式</b><p class="prose">{{ data.problem.outputSpec }}</p></div>
      </div>
      <div v-if="data.sample" class="fields">
        <div>样例输入<pre>{{ data.sample.inputData }}</pre></div>
        <div>预期输出<pre>{{ data.sample.expectedOutput }}</pre></div>
      </div>
    </template>
  </section>
</template>

<style scoped>
.peek { padding:6px 22px 20px; display:grid; grid-template-columns:minmax(0,1fr); gap:12px; font-size:13px }
pre { background:var(--surface); margin-top:5px; max-height:125px }
@media(max-width:600px) { .peek { padding:4px 12px 18px } }
</style>
