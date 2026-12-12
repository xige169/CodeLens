<script setup lang="ts">
import { ref } from 'vue'
import { onBeforeRouteLeave, useRoute, useRouter } from 'vue-router'
import { ArrowLeft, Clock3, Cpu, FileCode2, History, Send } from '@lucide/vue'
import { message, request, useLoad } from '../api'
import { difficulties, kindName } from '../format'
import type { Options, Problem, Submission, TestCase, Ticket } from '../types'
import CodeEditor from '../components/CodeEditor.vue'
import LoadState from '../components/LoadState.vue'

const route = useRoute()
const router = useRouter()
const path = '/problems/' + route.params.id
const template = '#include <iostream>\nusing namespace std;\n\nint main() {\n    \n    return 0;\n}\n'
const code = ref(template)
const saved = ref(template)
const busy = ref(false)
const failure = ref('')
const { data, error, retry } = useLoad(async signal => {
  const from = String(route.query.from ?? '')
  const [problem, samples, options, previous] = await Promise.all([
    request<Problem>(path, 'GET', undefined, signal),
    request<TestCase[]>(path + '/samples', 'GET', undefined, signal),
    request<Options>(path + '/submission-options', 'GET', undefined, signal),
    /^\d+$/.test(from) ? request<Submission>('/submissions/' + from, 'GET', undefined, signal) : null,
  ])
  if (previous) {
    if (previous.problem.id !== problem.id) throw new Error('该提交不属于当前题目')
    saved.value = code.value = previous.sourceCode
  }
  return { problem, samples, options, previous }
})

onBeforeRouteLeave(() => code.value === saved.value || confirm('离开后未提交的代码会丢失，确定离开？'))

function replaceCode(text: string) {
  if (code.value !== template && code.value !== text && !confirm('用所选代码覆盖当前编辑内容？')) return
  code.value = text
}

async function submit() {
  if (!data.value || busy.value) return
  busy.value = true
  failure.value = ''
  const sourceCode = code.value
  try {
    const result = await request<Ticket>('/submissions', 'POST', {
      problemId: data.value.problem.id, sourceCode, language: 'CPP17',
    })
    saved.value = sourceCode
    await router.push('/evaluations/' + result.evaluationId)
  } catch (e) {
    failure.value = message(e)
  } finally {
    busy.value = false
  }
}
</script>

<template>
  <LoadState v-if="!data" :error="error" @retry="retry" />
  <div v-else class="stack">
    <div class="between">
      <RouterLink class="back" to="/problems"><ArrowLeft />练习题库</RouterLink>
      <RouterLink class="row" :to="{ path:'/submissions', query:{ problemId: data.problem.id } }"><History :size="16" />本题提交</RouterLink>
    </div>
    <div class="split workspace">
      <section class="panel pad stack">
        <div class="row">
          <h1>{{ data.problem.title }}</h1>
          <span class="badge blue">{{ difficulties[data.problem.difficulty] ?? data.problem.difficulty }}</span>
        </div>
        <div class="row muted">
          <span>#{{ data.problem.id }} · 版本 {{ data.problem.revision }}</span>
          <Clock3 :size="15"/>{{ data.problem.timeLimitMs }} ms
          <Cpu :size="15"/>{{ data.problem.memoryMb }} MB
        </div>
        <div v-for="(label,key) in { description:'题目描述', inputSpec:'输入格式', outputSpec:'输出格式' }" :key="key">
          <h3>{{ label }}</h3>
          <p class="prose">{{ data.problem[key] }}</p>
        </div>
        <h3>公开样例</h3>
        <p v-if="!data.samples.length" class="muted">本题未设置公开样例</p>
        <div v-for="(item,i) in data.samples" :key="item.id" class="sample">
          <p class="muted">样例 {{ i+1 }} · {{ kindName(item.kind) }}用例</p>
          <div class="fields">
            <div>输入<pre>{{ item.inputData }}</pre></div>
            <div>预期输出<pre>{{ item.expectedOutput }}</pre></div>
          </div>
        </div>
      </section>
      <section class="panel pad stack">
        <div class="between">
          <h2 class="row"><FileCode2 />main.cpp</h2>
          <div class="row"><span class="badge">C++17</span><button class="link" @click="replaceCode(template)">重置</button></div>
        </div>
        <p v-if="data.previous" class="muted">
          已载入提交 #{{ data.previous.id }} 的源码。再次提交会创建新记录。
          <strong v-if="data.previous.problem.revision !== data.problem.revision">题目已更新，请核对当前题面。</strong>
        </p>
        <div v-if="data.options.judgeMode === 'MOCK'" class="notice">
          <p v-if="data.options.examples.length">模拟判题只识别预置源码。载入示例后直接提交，修改字符或换行会导致匹配失败。</p>
          <p v-else>当前题目版本没有模拟数据。需要教师启用 Docker 判题后才能评测。</p>
          <div class="row">
            <button v-for="ex in data.options.examples" :key="ex.kind" class="link" @click="replaceCode(ex.sourceCode)">
              载入{{ ex.kind === 'BOUNDARY' ? '边界' : '逻辑' }}错误示例
            </button>
          </div>
        </div>
        <div v-if="data.options.llmMode === 'ONLINE'" class="notice">提交后源码会发送给配置的在线模型进行分析。</div>
        <div v-else-if="data.options.judgeMode === 'DOCKER'" class="notice">真实判题已启用。模拟模型仅为预置源码提供反馈，其他代码保留规则评分。</div>
        <CodeEditor v-model="code" label="C++ 源码" />
        <p v-if="failure" class="alert" role="alert">{{ failure }}</p>
        <div class="between">
          <span class="muted" :class="{ danger: code.length > 65536 }">{{ code.length }} / 65536 字符</span>
          <button class="primary" :disabled="busy || !code.trim() || code.length > 65536 || (data.options.judgeMode === 'MOCK' && !data.options.examples.length)" @click="submit">
            <Send />{{ busy ? '正在提交…' : '提交评测' }}
          </button>
        </div>
      </section>
    </div>
  </div>
</template>

<style scoped>
.workspace { grid-template-columns:minmax(0,4fr) minmax(0,6fr); align-items:start }
h3 + p,pre,.notice .row:not(:empty) { margin-top:8px }
.sample { color:#435475; font-size:13px }
.sample .fields { margin-top:12px }
@media(max-width:900px) { .workspace { grid-template-columns:minmax(0,1fr) } }
</style>
