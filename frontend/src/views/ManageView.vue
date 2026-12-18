<script setup lang="ts">
import { computed, nextTick, onMounted, onBeforeUnmount, reactive, ref, watch } from 'vue'
import { onBeforeRouteLeave, onBeforeRouteUpdate, useRoute, useRouter } from 'vue-router'
import { ArrowLeft, Eye, EyeOff, Plus, Save, Trash2, NotebookPen, FileCode2, ListChecks, ChevronDown } from '@lucide/vue'
import { message, request, useLoad } from '../api'
import { difficulties, kindName, stages } from '../format'
import type { CaseInput, Problem, ProblemInput, TestCase } from '../types'
import TypeScale from '../components/TypeScale.vue'
import { fontSize } from '../editorPreferences'
import StatementPreview from '../components/StatementPreview.vue'
import CaseAudit from '../components/CaseAudit.vue'
import CaseImport from '../components/CaseImport.vue'
import CodeEditor from '../components/CodeEditor.vue'
import LoadState from '../components/LoadState.vue'

const router = useRouter()
const route = useRoute()
const id = Number(route.params.id)
const path = '/problems/' + id
const tab = ref<'statement' | 'reference' | 'cases'>('statement')
const busy = ref(false)
const failure = ref('')
const success = ref('')
const kind = ref('')
const visibility = ref('')
const editorForm = ref<HTMLFormElement>()
const saveButton = ref<HTMLButtonElement>()
const folded = ref(new Set<CaseInput>())
const original = reactive({ statement: '', reference: '', cases: '' })
const lastBatch = ref<CaseInput[]>([])
const { data, error, retry } = useLoad(async signal => {
  let problem: Problem | undefined
  let reference = ''
  let cases: CaseInput[] = []
  let statement: ProblemInput = {
    title: '', description: '', difficulty: 'EASY', inputSpec: '', outputSpec: '', timeLimitMs: 2000, memoryMb: 256,
  }
  if (route.params.id) {
    const [p, answer, tests] = await Promise.all([
      request<Problem>(path, 'GET', undefined, signal),
      request<{referenceCode: string | null}>(path + '/reference', 'GET', undefined, signal),
      request<TestCase[]>(path + '/test-cases', 'GET', undefined, signal),
    ])
    problem = p
    const { title, description, difficulty, inputSpec, outputSpec, timeLimitMs, memoryMb } = p
    statement = { title, description, difficulty, inputSpec, outputSpec, timeLimitMs, memoryMb }
    reference = answer.referenceCode ?? ''
    cases = tests.map(({ kind, visible, inputData, expectedOutput, feature }) => ({ kind, visible, inputData, expectedOutput, feature }))
  }
  const draft = { statement, reference, cases }
  original.statement = JSON.stringify(statement)
  original.reference = reference
  original.cases = JSON.stringify(cases)
  return reactive({ problem, draft })
})
const changes = computed(() => {
  const draft = data.value?.draft
  return {
    statement: !!draft && JSON.stringify(draft.statement) !== original.statement,
    reference: !!draft && draft.reference !== original.reference,
    cases: !!draft && JSON.stringify(draft.cases) !== original.cases,
  }
})
// Project only the exact public fields here, before opening the dialog.
const publicSamples = computed(() => (data.value?.draft.cases ?? [])
  .filter(row => row.visible === true)
  .map(({ kind, inputData, expectedOutput }) => ({ kind, inputData, expectedOutput })))
const dirty = computed(() => Object.values(changes.value).some(Boolean))
watch(dirty, (changed, _, cleanup) => {
  if (!changed) return
  const warn = (event: BeforeUnloadEvent) => {
    event.preventDefault()
    event.returnValue = true
  }
  window.addEventListener('beforeunload', warn)
  cleanup(() => window.removeEventListener('beforeunload', warn))
})
const published = computed(() => data.value?.problem?.status === 'PUBLISHED')
const requirements = computed(() => {
  if (!data.value) return ''
  const { reference, cases } = data.value.draft
  const missing = []
  if (!reference.trim()) missing.push('参考答案')
  if (!cases.some(c => c.kind === 'NORMAL')) missing.push('普通用例')
  if (!cases.some(c => c.kind === 'BOUNDARY')) missing.push('边界用例')
  return missing.length ? '发布前还需添加' + missing.join('、') : ''
})

const confirmLeave = () => !busy.value && (!dirty.value || confirm('离开后会丢失未保存的修改，继续离开？'))
onBeforeRouteLeave(confirmLeave)
onBeforeRouteUpdate(confirmLeave)

function saveShortcut(event:KeyboardEvent) {
  if (event.key.toLowerCase() !== 's' || !(event.ctrlKey || event.metaKey) || event.altKey || event.shiftKey || event.isComposing) return
  event.preventDefault()
  if (event.repeat || busy.value || document.querySelector('dialog[open]') || !saveButton.value || saveButton.value.disabled) return
  editorForm.value?.requestSubmit(saveButton.value)
}
onMounted(() => window.addEventListener('keydown', saveShortcut))
onBeforeUnmount(() => window.removeEventListener('keydown', saveShortcut))

function toggleCase(item:CaseInput) {
  if (folded.value.has(item)) folded.value.delete(item)
  else folded.value.add(item)
}
function changeTab(next: typeof tab.value) {
  if (next === tab.value || busy.value || !data.value) return
  success.value = failure.value = ''
  tab.value = next
  if (editorForm.value && editorForm.value.getBoundingClientRect().top < 0) {
    editorForm.value.scrollIntoView({ block:'start' })
  }
}
function appendCases(rows: CaseInput[]) {
  const cases = data.value!.draft.cases
  if (busy.value || rows.length + cases.length > 100) return
  cases.push(...rows)
  lastBatch.value = rows
  kind.value = visibility.value = failure.value = success.value = ''
}
// Rows are append-only except for removal/restoration. Keep order independent of filters and batch withdrawals.
const order = new WeakMap<CaseInput, number>()
let sequence = 0
const removed = ref<{ row: CaseInput; number: number }[]>([])
const selected = ref(0)
const undoButton = ref<HTMLButtonElement>()
async function removeCase(index: number) {
  const cases = data.value!.draft.cases
  const row = cases[index]!
  for (const item of cases) if (!order.has(item)) order.set(item, ++sequence)
  removed.value.unshift({ row, number: index + 1 })
  selected.value = 0
  if (removed.value.length > 100) removed.value.pop()
  folded.value.delete(row)
  cases.splice(index, 1)
  await nextTick()
  undoButton.value?.focus()
}
function undoDelete() {
  const cases = data.value!.draft.cases
  if (busy.value || cases.length >= 100) return
  const [entry] = removed.value.splice(selected.value, 1)
  selected.value = 0
  if (!entry) return
  const index = cases.filter(row => (order.get(row) ?? Infinity) < order.get(entry.row)!).length
  cases.splice(index, 0, entry.row)
  locateCase(index)
}
function undoBatch() {
  if (!confirm('移除最近追加的这批用例？本批后续编辑也会丢失。')) return
  const draft = data.value!.draft
  draft.cases = draft.cases.filter(row => !lastBatch.value.includes(row))
  removed.value = removed.value.filter(entry => !lastBatch.value.includes(entry.row))
  selected.value = 0
  lastBatch.value.forEach(item => folded.value.delete(item))
  lastBatch.value = []
}
async function locateCase(index: number, reset = true) {
  if (reset) kind.value = visibility.value = ''
  const item = data.value?.draft.cases[index]
  if (item) folded.value.delete(item)
  await nextTick()
  const input = document.getElementById('case-input-' + index)
  input?.focus({ preventScroll: true })
  input?.scrollIntoView({ block: 'center' })
}
function addCase() {
  const cases = data.value!.draft.cases
  cases.push({ kind: kind.value === 'BOUNDARY' ? 'BOUNDARY' : 'NORMAL', visible: false,
    feature: '', inputData: '', expectedOutput: '' })
  if (visibility.value === 'true') visibility.value = ''
  locateCase(cases.length - 1, false)
}
function matches(c: CaseInput) {
  return (!kind.value || kind.value === c.kind) && (!visibility.value || visibility.value === String(c.visible))
}

async function save(toggle = false) {
  if (!data.value || busy.value || (toggle ? dirty.value : !changes.value[tab.value])) return
  const { draft, problem } = data.value
  success.value = failure.value = ''
  if (toggle && published.value && !confirm('下架后学生将无法浏览或提交这道题，确定下架？')) return
  if (!toggle && published.value && !confirm('保存会立即更新已发布的题目并生成新版本，继续保存？')) return
  busy.value = true
  try {
    if (!problem) {
      const created = await request<{id:number}>('/problems', 'POST', draft.statement)
      original.statement = JSON.stringify(draft.statement)
      busy.value = false
      await router.replace('/problems/' + created.id + '/edit')
      return
    }
    if (toggle) {
      const status = published.value ? 'OFFLINE' : 'PUBLISHED'
      await request(path + '/status', 'PATCH', { status })
      problem.status = status
      success.value = '题目' + stages[status]
    } else {
      if (tab.value === 'statement') {
        await request(path, 'PUT', draft.statement)
        Object.assign(problem, draft.statement)
        original.statement = JSON.stringify(draft.statement)
      } else if (tab.value === 'reference') {
        const referenceCode = draft.reference
        await request(path + '/reference', 'PUT', { referenceCode })
        original.reference = referenceCode
      } else {
        await request(path + '/test-cases', 'PUT', draft.cases)
        original.cases = JSON.stringify(draft.cases)
        lastBatch.value = []
        removed.value = []
      }
      problem.revision++
      success.value = '已保存，题目已更新'
    }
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
      <RouterLink class="back" to="/problems"><ArrowLeft />题目管理</RouterLink>
      <RouterLink v-if="data.problem" :to="{path:'/evaluations',query:{problemId:id}}">本题评测历史</RouterLink>
    </div>
    <div class="between">
      <div class="row">
        <h1>{{ data.problem?.title || '新建题目' }}</h1>
        <template v-if="data.problem">
          <span class="badge" :class="{good:published}">{{ stages[data.problem.status] }}</span>
          <small>v{{ data.problem.revision }}</small>
        </template>
      </div>
      <div class="row">
        <StatementPreview :statement="data.draft.statement" :samples="publicSamples" :disabled="busy"
          :unsaved="changes.statement || changes.cases"/>
        <template v-if="data.problem">
          <span v-if="dirty" class="muted">请先保存修改</span>
          <span v-else-if="!published" class="muted">{{ requirements }}</span>
          <button :disabled="busy || dirty || (!published && !!requirements)" @click="save(true)">
            <EyeOff v-if="published" /><Eye v-else />{{ published ? '下架题目' : '发布题目' }}
          </button>
        </template>
      </div>
    </div>
    <section class="collection author" :class="{creating:!data.problem}">
      <aside v-if="data.problem" class="side">
        <div class="rail" role="group" aria-label="编辑内容">
          <button @click="changeTab('statement')" :aria-pressed="tab==='statement'"><NotebookPen/>题面信息<i v-if="changes.statement" aria-label="未保存" class="dot">●</i></button>
          <button @click="changeTab('reference')" :aria-pressed="tab==='reference'"><FileCode2/>参考答案<i v-if="changes.reference" aria-label="未保存" class="dot">●</i></button>
          <button @click="changeTab('cases')" :aria-pressed="tab==='cases'"><ListChecks/>测试用例 ({{ data.draft.cases.length }})<i v-if="changes.cases" aria-label="未保存" class="dot">●</i></button>
        </div>
        <div v-if="tab==='cases' && data.draft.cases.length" class="case-index">
          <small>定位用例 · {{ data.draft.cases.filter(matches).length }} 条匹配</small>
          <div>
            <button v-for="(item,i) in data.draft.cases" :key="i" v-show="matches(item)"
              :disabled="busy" :class="{shared:item.visible}" :aria-label="'跳转到用例 '+(i+1)"
              :title="kindName(item.kind)+(item.visible?' · 公开':' · 隐藏')" @click="locateCase(i,false)">{{ i+1 }}</button>
          </div>
        </div>
      </aside>
      <form ref="editorForm" class="panel stack pad" :class="tab" @submit.prevent="save()">
        <p v-if="published" class="notice">保存后立即生成新版本。历史评测保留原始快照，预置题修改后将无法匹配原有模拟数据。</p>
        <p v-else-if="!data.problem" class="notice">先创建草稿，再添加参考答案和测试用例并发布。</p>
        <fieldset :disabled="busy" class="stack" :key="tab">
          <template v-if="tab === 'statement'">
            <label>题目名称<input v-model="data.draft.statement.title" required maxlength="200"></label>
            <div class="fields limits">
              <label>难度<select v-model="data.draft.statement.difficulty">
                <option v-if="!difficulties[data.draft.statement.difficulty]">{{ data.draft.statement.difficulty }}</option>
                <option v-for="(label,key) in difficulties" :key="key" :value="key">{{ label }}</option>
              </select></label>
              <label>时间限制 (ms)<input v-model.number="data.draft.statement.timeLimitMs" type="number" required min="100" max="10000"></label>
              <label>内存限制 (MB)<input v-model.number="data.draft.statement.memoryMb" type="number" required min="64" max="512"></label>
            </div>
            <label>题目描述<textarea v-model="data.draft.statement.description" rows="5" required maxlength="15000" /></label>
            <div class="fields">
              <label>输入格式<textarea v-model="data.draft.statement.inputSpec" rows="3" required maxlength="8000" /></label>
              <label>输出格式<textarea v-model="data.draft.statement.outputSpec" rows="3" required maxlength="8000" /></label>
            </div>
          </template>
          <template v-else-if="tab === 'reference'">
            <div class="between"><h2>C++17 参考答案</h2><TypeScale v-model="fontSize"/><small>{{ data.draft.reference.length }} / 65536 字符</small></div>
            <CodeEditor v-model="data.draft.reference" label="参考答案" />
          </template>
          <template v-else>
            <CaseImport :available="100 - data.draft.cases.length" @append="appendCases" />
            <CaseAudit :rows="data.draft.cases" @locate="locateCase" />
            <p class="muted">每题最多 100 条。手动新增默认为隐藏。特征摘要对学生可见，请勿填写隐藏输入或答案。保存会整组更新，包括被筛选隐藏的用例。</p>
            <div class="between">
              <div class="row">
                <select v-model="kind" aria-label="按类别筛选">
                  <option value="">全部类别</option><option value="NORMAL">普通</option><option value="BOUNDARY">边界</option>
                </select>
                <select v-model="visibility" aria-label="按可见性筛选">
                  <option value="">全部可见性</option><option value="true">公开</option><option value="false">隐藏</option>
                </select>
              </div>
              <div class="row">
                <button v-if="data.draft.cases.length" type="button" class="link"
                  @click="folded=folded.size ? new Set() : new Set(data.draft.cases)">{{ folded.size ? '全部展开' : '全部收起' }}</button>
                <button type="button" :disabled="data.draft.cases.length >= 100" @click="addCase"><Plus />添加用例</button>
              </div>
            </div>
            <div v-if="removed.length" class="between restore">
              <span aria-live="polite">可恢复 {{ removed.length }} 条 · {{ data.draft.cases.length >= 100 ? '已满 100 条，请先腾出位置' : '保存前可逐条撤销，恢复后清除筛选' }}</span>
              <select v-if="removed.length > 1" v-model="selected" aria-label="选择要恢复的用例">
                <option v-for="(entry, i) in removed" :key="i" :value="i">
                  {{ i === 0 ? '最近删除' : '前 ' + (i + 1) + ' 次' }} · #{{ entry.number }} · {{ entry.row.visible ? '公开' : '隐藏' }} · {{ kindName(entry.row.kind) }}
                </option>
              </select>
              <button ref="undoButton" type="button" :disabled="data.draft.cases.length >= 100" @click="undoDelete">撤销删除</button>
            </div>
            <div v-if="!data.draft.cases.some(matches)" class="empty">当前没有符合条件的用例</div>
            <div v-for="(item,index) in data.draft.cases" v-show="matches(item)" :key="index" class="test stack" :class="{ shared:item.visible }">
              <div class="between">
                <div class="row">
                  <button class="icon open" type="button" :aria-label="'切换用例 '+(index+1)+' 详情'" :aria-expanded="!folded.has(item)" @click="toggleCase(item)"><ChevronDown/></button>
                  <strong>#{{ index + 1 }} · {{ item.feature || (item.visible ? '公开测试' : '隐藏测试') }}</strong>
                  <select v-model="item.kind" aria-label="用例类别">
                    <option v-for="k in ['NORMAL','BOUNDARY']" :key="k" :value="k">{{ kindName(k) }}</option>
                  </select>
                  <label class="row"><input v-model="item.visible" type="checkbox">公开样例</label>
                </div>
                <button type="button" class="danger" @click="removeCase(index)"><Trash2 />删除</button>
              </div>
              <div v-show="!folded.has(item)" class="stack contents">
                <div class="fields">
                  <label>输入数据<textarea :id="'case-input-' + index" v-model="item.inputData" class="mono" rows="3" maxlength="65536"/></label>
                  <label>预期输出<textarea v-model="item.expectedOutput" class="mono" rows="3" maxlength="65536"/></label>
                </div>
                <label>特征摘要<input v-model="item.feature" maxlength="120" placeholder="例如最小规模、零值"></label>
              </div>
            </div>
          </template>
        </fieldset>
        <div class="row">
          <button ref="saveButton" class="primary" title="保存当前页签 (Ctrl / ⌘ + S)" :disabled="busy || !changes[tab] || (tab === 'reference' && (!data.draft.reference.trim() || data.draft.reference.length > 65536))">
            <Save />{{ busy ? '正在保存…' : !data.problem ? '创建草稿' : tab === 'cases' ? '保存全部用例' : tab === 'reference' ? '保存参考答案' : '保存题面' }}
          </button>
          <button v-if="tab === 'cases' && lastBatch.some(row => data?.draft.cases.includes(row))" type="button" :disabled="busy" @click="undoBatch">撤回最近导入</button>
          <p v-if="failure" class="alert" role="alert">{{ failure }}</p>
          <p v-else-if="success && !changes[tab]" class="success" role="status">{{ success }}</p>
          <small v-else-if="dirty && data.problem">切换页签保留修改，每次只保存当前页签。</small>
          <kbd aria-hidden="true">Ctrl / ⌘ + S</kbd>
        </div>
      </form>
    </section>
  </div>
</template>

<style scoped>
.author { gap:22px }
.creating { grid-template-columns:minmax(0,1fr) }
.dot { font-size:10px; color:#ec9037; margin-left:auto; animation:enter .26s var(--ease) }
.case-index { border-top:1px dashed var(--edge); padding-top:16px }
.case-index > div { display:grid; grid-template-columns:repeat(auto-fill,minmax(36px,1fr)); gap:6px; max-height:42vh; overflow:auto; margin-top:9px }
.case-index button { min-height:35px; font:600 12px var(--mono); padding:0 }
.case-index .shared { background:var(--tint); color:var(--blue) }
.contents,fieldset { animation:enter .32s var(--ease) }
.author form { scroll-margin-top:16px }
.author .notice { font-size:13px }
.author kbd { margin-left:auto; font:12px var(--mono); color:var(--muted) }
.author form > .row p { padding:8px 12px; font-size:13px }
@media(max-width:800px) {
  .author { gap:10px }
  .author kbd,.case-index { display:none }
  .author .side { position:sticky; top:0; z-index:3; padding-block:8px; background:var(--paper) }
  .author form { scroll-margin-top:60px }
  .dot { margin-left:0 }
}
fieldset { min-inline-size:0; border:none; padding:0; margin:0 }
fieldset:disabled { pointer-events:none }
.restore select { max-width:100% }
.restore { padding:12px 16px; border-radius:12px; background:var(--tint); color:var(--blue); font-size:14px }
.test strong { max-width:280px }
form > .row:last-child { position:sticky; bottom:0; background:var(--surface); padding:14px 0; border-top:1px solid var(--line); z-index:2; margin-bottom:-12px }
.test { background:var(--paper); border:1px solid var(--line); border-radius:12px; padding:18px }
.test { transition:background .2s,border-color .2s; scroll-margin-bottom:100px }
.test.shared { background:var(--card-wash); border-color:var(--blue) }
.test label.row { cursor:pointer }
form :is(input,textarea,select) { scroll-margin-bottom:110px }
@media(min-width:940px) {
  .statement fieldset { grid-template-columns:minmax(0,1fr) minmax(0,1fr) }
  .statement .fields:not(.limits), .statement .limits { grid-column:2; grid-template-columns:repeat(3,minmax(0,1fr)) }
  .statement .fields:not(.limits) { grid-row:2; grid-template-columns:1fr; gap:12px }
  .statement fieldset > label:nth-child(3) { grid-row:2; height:100%; grid-template-rows:auto 1fr }
  .statement fieldset > label:nth-child(3) textarea { min-height:100% }
}
@media(min-width:760px) { .limits { grid-template-columns:repeat(3,1fr) } }
</style>
