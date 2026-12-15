<script setup lang="ts">
import { computed, nextTick, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { onBeforeRouteLeave, onBeforeRouteUpdate, useRoute, useRouter } from 'vue-router'
import { ArrowLeft, FileCode2, Maximize2, Minimize2, History, RefreshCw, Send } from '@lucide/vue'
import { ApiError, message, request, useLoad, user } from '../api'
import { draftPrefix } from '../drafts'
import ProblemStatement from '../components/ProblemStatement.vue'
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
const focused = ref(false)
const statement = ref<HTMLElement>()
const coding = ref<HTMLElement>()
function jumpTo(element?: HTMLElement) {
  element?.focus({ preventScroll: true })
  element?.scrollIntoView({ block: 'start' })
}
async function toggleFocus() {
  focused.value = !focused.value
  await nextTick()
  // On narrow layouts the statement above the editor can be several screens tall.
  if (window.matchMedia('(max-width:900px)').matches) jumpTo(coding.value)
}
function escapeFocus(event: KeyboardEvent) {
  if (event.key === 'Escape' && focused.value) toggleFocus()
}
onMounted(() => window.addEventListener('keydown', escapeFocus))
onBeforeUnmount(() => window.removeEventListener('keydown', escapeFocus))
const failure = ref('')
const stale = ref(false)
const exampleNames: Record<string,string> = { LOGIC: '逻辑', BOUNDARY: '边界', CE: '编译' }

async function loadProblem(signal?: AbortSignal) {
  const [problem, samples, options] = await Promise.all([
    request<Problem>(path, 'GET', undefined, signal),
    request<TestCase[]>(path + '/samples', 'GET', undefined, signal),
    request<Options>(path + '/submission-options', 'GET', undefined, signal),
  ])
  return { problem, samples, options }
}

const { data, error, retry } = useLoad(async signal => {
  const from = String(route.query.from ?? '')
  const [current, previous] = await Promise.all([
    loadProblem(signal),
    /^\d+$/.test(from) ? request<Submission>('/submissions/' + from, 'GET', undefined, signal) : null,
  ])
  if (previous) {
    if (previous.problem.id !== current.problem.id) throw new Error('该提交不属于当前题目')
    saved.value = code.value = previous.sourceCode
  }
  return { ...current, previous }
})

// Only public examples are listed, so do not reject a possible private fixture match.
const unknownExample = computed(() => data.value?.options.judgeMode === 'MOCK'
  && data.value.options.examples.length > 0 && !data.value.options.examples.some(ex => ex.sourceCode === code.value))
const draftError = ref(false)
const restored = ref(false)
const olderRevision = ref(false)
let draftKey = ''

// App remounts this view for each full route, including changes to ?from.
watch(data, current => {
  if (!current || !user.value || draftKey) return
  const key = draftPrefix(user.value.id) + current.problem.id + ':' + (current.previous?.id ?? 'new')
  try {
    const raw = sessionStorage.getItem(key)
    if (!raw) return
    const draft = JSON.parse(raw)
    if (typeof draft?.code !== 'string' || draft.code === saved.value) return
    code.value = draft.code
    restored.value = true
    olderRevision.value = draft.revision !== current.problem.revision
  } catch {
    draftError.value = true
  } finally {
    draftKey = key
  }
})

watch([code, saved], () => {
  if (!draftKey || !data.value) return
  try {
    if (code.value === saved.value) {
      sessionStorage.removeItem(draftKey)
      olderRevision.value = false
    } else {
      sessionStorage.setItem(draftKey, JSON.stringify({
        code: code.value, revision: data.value.problem.revision,
      }))
    }
    draftError.value = false
  } catch {
    draftError.value = true
  }
  restored.value = false
}, { flush: 'sync' })

function warnUnsaved(event: BeforeUnloadEvent) {
  if (draftError.value && code.value !== saved.value) {
    event.preventDefault()
    event.returnValue = true
  }
}
onMounted(() => window.addEventListener('beforeunload', warnUnsaved))
onBeforeUnmount(() => window.removeEventListener('beforeunload', warnUnsaved))

const confirmLeave = () => code.value === saved.value || !draftError.value || confirm('离开后未提交的代码会丢失，确定离开？')
onBeforeRouteLeave(confirmLeave)
onBeforeRouteUpdate(confirmLeave)

function replaceCode(text: string) {
  if ((code.value !== template || saved.value !== template) && code.value !== text && !confirm('用所选代码覆盖当前编辑内容？')) return
  code.value = text
}

async function refreshProblem() {
  if (!data.value || busy.value) return
  busy.value = true
  try {
    data.value = { ...await loadProblem(), previous: data.value.previous }
    stale.value = false
    failure.value = ''
    window.scrollTo(0, 0)
  } catch (e) {
    failure.value = '题面更新失败，已保留当前代码。' + message(e)
  } finally {
    busy.value = false
  }
}

async function submit() {
  if (!data.value || busy.value || stale.value) return
  busy.value = true
  failure.value = ''
  const sourceCode = code.value
  const { id, revision } = data.value.problem
  try {
    const result = await request<Ticket>('/submissions', 'POST', {
      problemId: id, revision, sourceCode, language: 'CPP17', allowOnline: data.value.options.llmMode === 'ONLINE',
    })
    saved.value = sourceCode
    await router.push('/evaluations/' + result.evaluationId)
  } catch (e) {
    stale.value = e instanceof ApiError && e.status === 409
    failure.value = stale.value ? (message(e).includes('在线模型') ? '在线模型已启用，本次未提交。更新题面并核对源码发送提示后再提交。' : '题目版本已更新，本次未提交。更新题面会保留当前代码，请核对后再提交。') : message(e)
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
    <div class="split workspace" :class="{ focused }">
      <section ref="statement" v-show="!focused" class="panel pad stack" tabindex="-1" aria-label="题面">
        <ProblemStatement :problem="data.problem" :samples="data.samples">
          <button class="link mobile-jump" @click="jumpTo(coding)">跳到代码编辑区 ↓</button>
        </ProblemStatement>
      </section>
      <section ref="coding" class="panel coding" tabindex="-1" aria-label="代码编辑区">
        <button v-if="!focused" class="link mobile-jump" @click="jumpTo(statement)">返回题面 ↑</button>
        <div class="between filebar">
          <h2 class="row"><FileCode2 />main.cpp</h2>
          <div class="row tools">
            <span v-if="data.options.judgeMode === 'DOCKER'" class="badge good">Docker 真实判题</span>
            <span v-else class="badge warn">模拟判题</span>
            <span class="badge">C++17</span>
            <button class="link" @click="replaceCode(template)">重置</button>
            <button class="icon" :aria-label="focused ? '退出专注模式' : '专注模式'" :aria-pressed="focused"
              :title="focused ? '退出专注模式 (Esc)' : '专注模式'" @click="toggleFocus">
              <Minimize2 v-if="focused"/><Maximize2 v-else/>
            </button>
          </div>
        </div>
        <p v-if="data.previous" class="muted">
          已载入之前提交的源码。再次提交会创建新记录。
          <strong v-if="data.previous.problem.revision !== data.problem.revision">题目已更新，请核对当前题面。</strong>
        </p>
        <div v-if="data.options.judgeMode === 'MOCK'" class="notice">
          <p v-if="data.options.examples.length">模拟判题只识别预置源码。请载入一份示例，保留原文和换行，再点击「提交评测」。</p>
          <p v-else>当前题目版本没有模拟数据。需要教师启用 Docker 判题后才能评测。</p>
          <div class="row examples">
            <button v-for="ex in data.options.examples" :key="ex.kind" :disabled="busy || stale || code === ex.sourceCode"
              @click="replaceCode(ex.sourceCode)">
              {{ code === ex.sourceCode ? '已载入' : '载入' }}{{ exampleNames[ex.kind] ?? ex.kind }}错误示例
            </button>
          </div>
        </div>
        <div v-if="data.options.llmMode === 'ONLINE'" class="notice">提交后源码会发送给配置的在线模型进行分析。</div>
        <div v-else-if="data.options.judgeMode === 'DOCKER'" class="notice">真实判题已启用。模拟模型仅为预置源码提供反馈，其他代码保留规则评分。</div>
        <p v-if="draftError" class="alert" role="alert">无法同步本标签页的草稿，请在离开前复制代码。</p>
        <div v-else-if="code !== saved" class="between muted">
          <span role="status">{{ restored ? '已恢复本标签页草稿' : '草稿已暂存于本标签页' }}，关闭标签页或退出登录后清除。</span>
          <button class="link" :disabled="busy" @click="replaceCode(saved)">丢弃草稿</button>
        </div>
        <p v-if="olderRevision" class="notice">草稿来自旧版题目，请核对当前题面后再提交。</p>
        <CodeEditor v-model="code" label="C++ 源码" />
        <p v-if="unknownExample && !stale" class="notice">当前代码与公开示例不一致。模拟判题不会编译源码，若未命中预置数据，本轮将无法评分。</p>
        <p v-if="failure" class="alert" role="alert">{{ failure }}</p>
        <div class="between dock">
          <span class="muted" :class="{ danger: code.length > 65536 }">{{ code.length }} / 65536 字符</span>
          <button v-if="stale" class="primary" :disabled="busy" @click="refreshProblem">
            <RefreshCw />{{ busy ? '正在更新…' : '更新题面' }}
          </button>
          <button v-else class="primary" :disabled="busy || !code.trim() || code.length > 65536 || (data.options.judgeMode === 'MOCK' && !data.options.examples.length)" @click="submit">
            <Send />{{ busy ? '正在提交…' : '提交评测' }}
          </button>
        </div>
      </section>
    </div>
  </div>
</template>

<style scoped>
.workspace { grid-template-columns:minmax(0,39fr) minmax(0,61fr); align-items:start; gap:16px }
.workspace section:first-child { gap:17px; padding:22px 25px }
.workspace .notice { font-size:13px; padding:10px 14px }
.coding { display:flex; flex-direction:column; overflow:hidden }
.coding > * { flex-shrink:0; padding:10px 18px }
.coding > .notice,.coding > .alert { border-radius:0 }
.coding .filebar { padding:10px 16px; gap:6px; background:#1e3747; color:#f6fbfc }
.filebar .link,.filebar .icon { color:#a1e7dd }
.filebar .icon:hover { background:#ffffff14 }
.filebar .badge { color:#e4f0f6; background:#3a5466 }
.filebar .warn { background:#554737; color:#ffcf91 }
.filebar .good { background:#194e4a; color:#98fadb }
.coding h2 { font:650 15px var(--mono) }
.coding h2 svg { color:#69e7cf }
.coding .editor { border-radius:0; padding:0; flex:1 0 245px; background:#122534; position:relative }
.coding :deep(.cm-editor) { height:100%; position:absolute; inset:0 }
.dock { padding:12px 17px; gap:10px }
.dock .muted { font:12px var(--mono) }
.workspace.focused { grid-template-columns:minmax(0,1fr) }
@media(min-width:901px) {
  .workspace section:first-child { max-height:max(550px,calc(100svh - 170px)); overflow:auto; scrollbar-width:thin }
  .coding { min-height:max(550px,calc(100svh - 170px)) }
  .focused .coding { animation:widen .45s var(--ease) }
  @keyframes widen { from { clip-path:inset(0 0 0 40% round 18px) } to { clip-path:inset(0 round 18px) } }
}
@media(max-width:620px) {
  .coding .tools { gap:5px; flex:1; justify-content:flex-end }
  .coding .tools .badge { padding:0 6px }
  .coding .tools .badge:nth-child(2) { display:none }
  .coding .between { gap:6px }
  .coding h2 { font-size:14px; gap:4px }
  .coding .dock .primary { min-width:0 }
}
.coding .primary { min-width:140px }
.notice .row:not(:empty) { margin-top:8px }
.examples button { padding:5px 10px; min-height:34px; font-size:13px; color:var(--blue); border-color:var(--edge) }
.examples button:disabled { background:transparent; color:var(--subink); opacity:1 }
.mobile-jump { display:none }
@media(max-width:900px) {
  .workspace { grid-template-columns:minmax(0,1fr) }
  .workspace section { scroll-margin-top:12px }
  .coding .editor { flex-basis:clamp(265px,42svh,510px) }
  .focused .editor { flex-basis:max(285px,calc(100svh - 360px)) }
  .workspace section:first-child { padding:18px }
  .examples { gap:5px }
  .examples button { padding-inline:7px; font-size:12px }
  .mobile-jump { display:inline-flex; justify-self:start; min-height:36px }
}
</style>
