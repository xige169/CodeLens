<script setup lang="ts">
import { computed, nextTick, reactive, ref, watch } from 'vue'
import { onBeforeRouteLeave, onBeforeRouteUpdate, useRoute, useRouter } from 'vue-router'
import { ArrowLeft, Eye, EyeOff, Plus, Save, Trash2 } from '@lucide/vue'
import { message, request, useLoad } from '../api'
import { difficulties, kindName, stages } from '../format'
import type { CaseInput, Problem, ProblemInput, TestCase } from '../types'
import StatementPreview from '../components/StatementPreview.vue'
import CaseAudit from '../components/CaseAudit.vue'
import CaseImport from '../components/CaseImport.vue'
import CodeEditor from '../components/CodeEditor.vue'
import TopicIcon from '../components/TopicIcon.vue'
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

function changeTab(next: typeof tab.value) {
  if (next === tab.value || busy.value || !data.value) return
  success.value = failure.value = ''
  tab.value = next
}
function appendCases(rows: CaseInput[]) {
  const cases = data.value!.draft.cases
  if (busy.value || rows.length + cases.length > 100) return
  cases.push(...rows)
  lastBatch.value = rows
  kind.value = visibility.value = failure.value = success.value = ''
}
function undoBatch() {
  if (!confirm('移除最近追加的这批用例？本批后续编辑也会丢失。')) return
  const draft = data.value!.draft
  draft.cases = draft.cases.filter(row => !lastBatch.value.includes(row))
  lastBatch.value = []
}
async function locateCase(index: number) {
  kind.value = visibility.value = ''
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
        <TopicIcon v-if="data.problem" :title="data.problem.title"/>
        <h1>{{ data.problem?.title || '新建题目' }}</h1>
        <template v-if="data.problem">
          <span class="badge" :class="{good:published}">{{ stages[data.problem.status] }}</span>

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
    <p v-if="data.problem && published" class="notice">修改题面、参考答案或用例会生成新版本。历史评测保留原始快照，预置题修改后将无法匹配原有模拟数据。</p>
    <p v-else-if="!data.problem" class="notice">先创建草稿，再添加参考答案和测试用例并发布。</p>
    <section class="panel">
      <div v-if="data.problem" class="tabs">
        <button :class="{active:tab==='statement'}" @click="changeTab('statement')" :aria-pressed="tab==='statement'">题面信息<span v-if="changes.statement" aria-label="未保存" class="dot">●</span></button>
        <button :class="{active:tab==='reference'}" @click="changeTab('reference')" :aria-pressed="tab==='reference'">参考答案<span v-if="changes.reference" aria-label="未保存" class="dot">●</span></button>
        <button :class="{active:tab==='cases'}" @click="changeTab('cases')" :aria-pressed="tab==='cases'">测试用例 ({{ data.draft.cases.length }})<span v-if="changes.cases" aria-label="未保存" class="dot">●</span></button>
      </div>
      <form class="stack pad" :class="tab" @submit.prevent="save()">
        <fieldset :disabled="busy" class="stack">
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
            <div class="between"><h2>C++17 参考答案</h2><small>{{ data.draft.reference.length }} / 65536 字符</small></div>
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
              <button type="button" :disabled="data.draft.cases.length >= 100" @click="addCase"><Plus />添加用例</button>
            </div>
            <div v-if="!data.draft.cases.some(matches)" class="empty">当前没有符合条件的用例</div>
            <div v-for="(item,index) in data.draft.cases" v-show="matches(item)" :key="index" class="test stack" :class="{ shared:item.visible }">
              <div class="between">
                <div class="row">
                  <strong>#{{ index + 1 }} · {{ item.feature || (item.visible ? '公开测试' : '隐藏测试') }}</strong>
                  <select v-model="item.kind" aria-label="用例类别">
                    <option v-for="k in ['NORMAL','BOUNDARY']" :key="k" :value="k">{{ kindName(k) }}</option>
                  </select>
                  <label class="row"><input v-model="item.visible" type="checkbox">公开样例</label>
                </div>
                <button type="button" class="danger" @click="data.draft.cases.splice(index,1)"><Trash2 />删除</button>
              </div>
              <div class="fields">
                <label>输入数据<textarea :id="'case-input-' + index" v-model="item.inputData" class="mono" rows="3" maxlength="65536"/></label>
                <label>预期输出<textarea v-model="item.expectedOutput" class="mono" rows="3" maxlength="65536"/></label>
              </div>
              <label>特征摘要<input v-model="item.feature" maxlength="120" placeholder="例如最小规模、零值"></label>
            </div>
          </template>
        </fieldset>
        <p v-if="failure" class="alert" role="alert">{{ failure }}</p>
        <p v-else-if="success && !changes[tab]" class="success" role="status">{{ success }}</p>
        <div class="row">
          <button class="primary" :disabled="busy || !changes[tab] || (tab === 'reference' && (!data.draft.reference.trim() || data.draft.reference.length > 65536))">
            <Save />{{ busy ? '正在保存…' : !data.problem ? '创建草稿' : tab === 'cases' ? '保存全部用例' : tab === 'reference' ? '保存参考答案' : '保存题面' }}
          </button>
          <button v-if="tab === 'cases' && lastBatch.some(row => data?.draft.cases.includes(row))" type="button" :disabled="busy" @click="undoBatch">撤回最近导入</button>
          <small v-if="dirty && data.problem">切换页签保留修改，每次只保存当前页签。</small>
        </div>
      </form>
    </section>
  </div>
</template>

<style scoped>
.dot { font-size:10px; color:var(--amber) }
fieldset { min-inline-size:0; border:none; padding:0; margin:0 }
fieldset:disabled { pointer-events:none }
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
