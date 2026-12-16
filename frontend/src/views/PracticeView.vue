<script setup lang="ts">
import { computed, nextTick, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { onBeforeRouteLeave, useRoute, useRouter } from 'vue-router'
import {
  ArrowRight, Bookmark, Check, ChevronDown, Circle, CircleCheck, CircleDashed,
  Dices, History, LoaderCircle, Search, Trophy, X, Layers, ListRestart, Flag, Rows2, Rows3,
} from '@lucide/vue'
import { message, request, useLoad, user } from '../api'
import { difficulties } from '../format'
import { practiceState, rememberTrail, currentTrail, resume } from '../practice'
import type { Exercise } from '../types'
import LoadState from '../components/LoadState.vue'
import PagerBar from '../components/PagerBar.vue'
import PracticeDrawer from '../components/PracticeDrawer.vue'
import ProblemPeek from '../components/ProblemPeek.vue'
import TrailHead from '../components/TrailHead.vue'

const route = useRoute()
const router = useRouter()
const filters = [
  { key:'all', icon:Layers, label:'全部题目', matches: () => true },
  { key:'retry', icon:ListRestart, label:'待攻克', matches: (p: Exercise) => practiceState(p) === 'retry' },
  { key:'new', icon:Circle, label:'未开始', matches: (p: Exercise) => !p.attempts },
  { key:'passed', icon:CircleCheck, label:'已通过', matches: (p: Exercise) => p.passed },
  { key:'stars', icon:Bookmark, label:'收藏', matches: (p: Exercise) => p.bookmarked },
]
// Restore the student's exact list when returning via browser history.
const previous = history.state?.practice?.user === user.value?.id ? history.state.practice
  : history.state?.returnToPractice ? currentTrail(user.value)?.filters : undefined
const selected = ref(filters.find(f => f.key === (previous?.tab ?? route.query.tab))?.key ?? 'all')
const keyword = ref(String(previous?.keyword ?? route.query.title ?? ''))
const difficulty = ref(String(previous?.difficulty ?? route.query.difficulty ?? ''))
const sort = ref<string>(previous?.sort ?? 'default')
const page = ref<number>(previous?.page ?? 1)
const pageSize = 20
const compact = ref(false)
try { compact.value = localStorage.getItem('codelens-compact') === 'true' } catch { /* optional */ }
watch(compact, value => {
  try { localStorage.setItem('codelens-compact', String(value)) } catch { /* usable without storage */ }
})
const expanded = ref<number>()
const list = ref<HTMLElement>()
const drawer = ref<number>()
const search = ref<HTMLInputElement>()
const saving = ref(new Set<number>())
const warning = ref('')
const toast = ref('')
let toastTimer: ReturnType<typeof setTimeout>
const { data, error, retry } = useLoad(signal => request<Exercise[]>('/practice', 'GET', undefined, signal))
const exercises = computed(() => data.value ?? [])
const activeProblem = computed(() => exercises.value.find(p => p.id === drawer.value))
const count = computed(() => exercises.value.length)
const counts = computed(() => filters.map(tab => exercises.value.filter(tab.matches).length))
const passed = computed(() => exercises.value.filter(p => p.passed).length)
const percentage = computed(() => count.value ? Math.floor(100 * passed.value / count.value) : 0)
const filtered = computed(() => {
  const matches = filters.find(f => f.key === selected.value)!.matches
  const text = keyword.value.trim().toLowerCase()
  const rows = exercises.value.filter(p => matches(p) && (!difficulty.value || difficulty.value === p.difficulty)
    && (/^#\d+$/.test(text) ? '#' + p.id === text : p.title.toLowerCase().includes(text) || p.alias?.toLowerCase() === text))
  if (sort.value === 'recent') rows.sort((a,b) => (b.lastSubmissionId ?? 0) - (a.lastSubmissionId ?? 0))
  if (sort.value === 'high' || sort.value === 'low') rows.sort((a,b) => {
    if (a.bestScore == null || b.bestScore == null) return Number(a.bestScore == null) - Number(b.bestScore == null)
    return (a.bestScore - b.bestScore) * (sort.value === 'high' ? -1 : 1)
  })
  return rows
})
const recommendation = computed(() => {
  const open = filtered.value.filter(p => !p.passed && !p.inProgress)
  return open.filter(p => p.attempts).sort((a,b) => (b.lastSubmissionId ?? 0) - (a.lastSubmissionId ?? 0))[0]
    ?? open[0] ?? filtered.value.filter(p => !p.inProgress).sort((a,b) => (a.bestScore ?? -1) - (b.bestScore ?? -1))[0]
})
const visible = computed(() => filtered.value.slice((page.value - 1)*pageSize,page.value*pageSize))
watch([selected, keyword, difficulty, sort], () => { page.value=1 })
watch(filtered, rows => { page.value=Math.min(page.value,Math.max(1,Math.ceil(rows.length/pageSize))) })

const settings = computed(() => ({
  tab:selected.value, keyword:keyword.value, difficulty:difficulty.value, sort:sort.value, page:page.value,
}))
watch(settings, value => {
  expanded.value = undefined
  history.replaceState({ ...history.state, practice:{ ...value, user:user.value?.id } }, '')
})
onBeforeRouteLeave(to => {
  if (user.value && data.value && to.path.startsWith('/problems/')) {
    rememberTrail(user.value, filtered.value, settings.value)
  }
})

function togglePreview(id:number) {
  expanded.value = expanded.value === id ? undefined : id
}

async function changePage(value:number) {
  page.value = value
  await nextTick()
  list.value?.scrollIntoView({ block:'start' })
}

async function move(index:number) {
  const target = (page.value - 1) * pageSize + index
  if (target < 0) return search.value?.focus()
  if (target >= filtered.value.length) return
  page.value = Math.floor(target / pageSize) + 1
  await nextTick()
  // TransitionGroup can still contain the departing page during this tick.
  list.value?.querySelector<HTMLElement>(`[data-exercise="${filtered.value[target].id}"]`)?.focus()
}

function clearFilters() {
  keyword.value = difficulty.value = ''
  sort.value = 'default'
  selected.value = 'all'
}
function shuffle() {
  const available = filtered.value.filter(p => !p.inProgress)
  const pool = available.filter(p => !p.passed)
  const choices = pool.length ? pool : available
  const pick = choices[Math.floor(Math.random() * choices.length)]
  if (pick) router.push(resume(pick))
}
async function bookmark(p: Exercise) {
  if (saving.value.has(p.id)) return
  saving.value.add(p.id)
  warning.value = ''
  try {
    await request('/practice/' + p.id + '/bookmark', p.bookmarked ? 'DELETE' : 'PUT')
    data.value = exercises.value.map(item => item.id === p.id ? { ...item, bookmarked: !p.bookmarked } : item)
    toast.value = (p.bookmarked ? '已取消收藏 · ' : '已收藏 · ') + p.title
    clearTimeout(toastTimer)
    toastTimer = setTimeout(() => { toast.value = '' }, 1900)
  } catch (e) {
    warning.value = message(e)
  } finally { saving.value.delete(p.id) }
}

// Refresh pending results without replacing the list with a loading state.
watch(data, (rows, _, cleanup) => {
  if (!rows?.some(p => p.inProgress)) return
  const controller = new AbortController()
  const timer = setTimeout(async () => {
    try {
      const next = await request<Exercise[]>('/practice','GET',undefined,controller.signal)
      if (!controller.signal.aborted) data.value = next
    } catch {
      if (!controller.signal.aborted) warning.value = '进度刷新失败，请重试。'
    }
  }, 4000)
  cleanup(() => { clearTimeout(timer); controller.abort() })
})

function find(event: KeyboardEvent) {
  if (event.key !== '/' || event.metaKey || event.ctrlKey || event.altKey || document.querySelector('dialog[open]') || event.isComposing) return
  if ((event.target as Element).closest('input,textarea,select,[contenteditable]')) return
  event.preventDefault()
  search.value?.select()
}
onMounted(() => window.addEventListener('keydown',find))
onBeforeUnmount(() => { window.removeEventListener('keydown',find); clearTimeout(toastTimer) })
</script>

<template>
  <LoadState v-if="!data" :error="error" @retry="retry"/>
  <div v-else class="stack practice">
    <TrailHead title="练习题库">
      <div class="row actions">
        <RouterLink v-if="recommendation" class="button primary" :to="resume(recommendation)" :title="recommendation.title">
          {{ recommendation.passed ? '再练一题' : recommendation.attempts ? '继续练习' : passed ? '挑战下一题' : '开始练习' }}
          <ArrowRight/>
        </RouterLink>
        <button :disabled="!recommendation" title="从筛选结果中随机选取，优先未通过的题目" @click="shuffle"><Dices/>随机一题</button>
      </div>
    </TrailHead>
    <div class="collection">
      <aside class="side">
        <section class="journey">
          <div class="between"><span class="row"><Flag :size="16"/>练习进度</span><strong>{{ percentage }}%</strong></div>
          <div class="trail" role="progressbar" aria-label="真实判题通过进度" :aria-valuenow="percentage" aria-valuemin="0" aria-valuemax="100">
            <span :style="{ width: percentage+'%' }"/>
          </div>
          <small>真实通过 {{ passed }} / {{ count }} 题</small>
        </section>
        <div class="rail" role="group" aria-label="练习筛选">
          <button v-for="(tab,i) in filters" :key="tab.key" :aria-label="tab.label" :aria-pressed="selected === tab.key" @click="selected=tab.key">
            <component :is="tab.icon"/>{{ tab.label }}<span :key="counts[i]">{{ counts[i] }}</span>
          </button>
        </div>
        <div class="shortcuts">
          <small><kbd>/</kbd>搜索题目</small>
          <small><kbd>↑ ↓</kbd>选择题目</small>
          <small><kbd>空格</kbd>速览题面</small>
          <small><kbd>回车</kbd>打开编辑器</small>
        </div>
      </aside>
      <section class="index" ref="list" :class="{ compact }">
        <form class="tools" @submit.prevent="page=1">
          <div class="field-icon">
            <button type="submit" class="icon search" aria-label="搜索"><Search/></button>
            <input ref="search" v-model="keyword" aria-label="搜索题目" placeholder="题名、代号或 #题号" maxlength="200"
              @keydown.esc="keyword=''" @keydown.down.prevent="!$event.isComposing && move(0)">
            <button v-if="keyword" class="icon" type="button" aria-label="清空搜索" @click="keyword='';search?.focus()"><X/></button>
            <kbd v-else>/</kbd>
          </div>
          <select v-model="difficulty" aria-label="难度筛选">
            <option value="">全部难度</option>
            <option v-for="(name,key) in difficulties" :key="key" :value="key">{{ name }}</option>
          </select>
          <select v-model="sort" aria-label="题目排序">
            <option value="default">默认排序</option>
            <option value="recent">最近练习</option>
            <option value="high">最高分优先</option>
            <option value="low">最低分优先</option>
          </select>
          <button class="density" type="button" aria-label="紧凑模式" :aria-pressed="compact" :title="compact?'显示摘要':'紧凑模式'" @click="compact=!compact">
            <Rows2 v-if="compact"/><Rows3 v-else/>
          </button>
        </form>
        <div v-if="keyword || difficulty || selected!=='all' || sort!=='default'" class="results between">
          <span aria-live="polite">共 {{ filtered.length }} 道题目</span>
          <span v-if="sort!=='default'" class="muted">{{ sort==='high'?'从高到低':sort==='low'?'从低到高':'最近提交优先' }}</span>
          <button class="link" @click="clearFilters">清除筛选</button>
        </div>
        <div v-if="warning" class="alert between" role="alert">{{ warning }}<button @click="warning='';retry()">刷新</button></div>
        <div v-if="!filtered.length" class="empty">
          <Bookmark v-if="selected==='stars'" :size="32"/><Search v-else :size="32"/>
          <h2>{{ !count ? '暂时没有已发布的题目' : selected==='stars' && !keyword && !difficulty ? '点击题目旁的书签，留到下次练习' : '没有符合条件的题目' }}</h2>
          <button v-if="count" class="link" @click="clearFilters">查看全部题目</button>
        </div>
        <template v-else>
          <TransitionGroup name="list" tag="div" class="sheet">
            <article v-for="(p,index) in visible" :key="p.id" class="exercise"
              :class="[practiceState(p), {opened:expanded===p.id}]" @keydown.esc="expanded=undefined">
              <div class="line">
                <span class="position">#{{ p.id }}</span>
                <div class="text">
                  <div class="row title">
                    <RouterLink :to="'/problems/'+p.id" class="topic-link" :data-exercise="p.id" @keydown.up.prevent="move(index-1)"
                      @keydown.down.prevent="move(index+1)" @keydown.space.prevent="!$event.repeat && togglePreview(p.id)">
                      <h3>{{ p.title }}</h3>
                    </RouterLink>
                    <small class="muted mobile-id">#{{ p.id }}</small>
                    <small v-if="p.alias" class="muted">{{ p.alias }}</small>
                    <span class="badge" :class="p.difficulty==='EASY'?'good':p.difficulty==='HARD'?'bad':'warn'">{{ difficulties[p.difficulty] || p.difficulty }}</span>
                  </div>
                  <p class="muted" v-if="expanded!==p.id">{{ p.description }}</p>
                </div>
                <div class="state">
                  <span v-if="p.passed"><CircleCheck/>已通过</span>
                  <span v-else-if="p.inProgress"><LoaderCircle class="spin"/>评测中</span>
                  <span v-else-if="p.simulatedPass"><CircleCheck/>模拟通过</span>
                  <span v-else-if="p.attempts"><CircleDashed/>{{ p.lastStatus==='FAILED' ? '待重试' : '未通过' }}</span>
                  <span v-else><Circle/>未开始</span>
                </div>
                <div class="record">
                  <RouterLink v-if="p.bestScore!==null" :to="'/evaluations/'+p.bestEvaluationId" title="查看最高分报告"
                    :aria-label="p.title+'最高分 '+p.bestScore+(p.simulatedScore ? '（模拟）' : '')+'，查看报告'">
                    <Trophy/>{{ p.bestScore }}<small v-if="p.simulatedScore">模拟</small>
                  </RouterLink>
                  <button v-if="p.lastSubmittedAt" class="link" :title="'最近提交 '+p.lastSubmittedAt.slice(0,16).replace('T',' ')"
                    @click="drawer=p.id" :aria-label="'查看'+p.title+'的练习记录'"><History/>{{ p.attempts }} 次</button>
                </div>
                <div class="row commands">
                  <button class="icon save" :aria-label="(p.bookmarked?'取消收藏':'收藏')+p.title" :aria-pressed="p.bookmarked"
                    :disabled="saving.has(p.id)" :title="p.bookmarked?'取消收藏':'收藏题目'" @click="bookmark(p)">
                    <Bookmark :fill="p.bookmarked?'currentColor':'none'"/>
                  </button>
                  <button class="icon open" :aria-label="'速览'+p.title" :aria-expanded="expanded===p.id" title="速览题面" @click="togglePreview(p.id)"><ChevronDown/></button>
                </div>
                <RouterLink v-if="p.inProgress && p.lastEvaluationId && !['FAILED','PARTIAL','COMPLETED'].includes(p.lastStatus || '')"
                  :to="'/evaluations/'+p.lastEvaluationId" class="go">看进度<ArrowRight/></RouterLink>
                <RouterLink v-else class="go" :to="resume(p)" :title="p.lastSubmissionId?'载入上次提交的代码':'打开编辑器'">
                  {{ p.passed ? '再练习' : p.attempts ? '继续练习' : '去练习' }}<ArrowRight/>
                </RouterLink>
              </div>
              <div class="fold"><div><ProblemPeek v-if="expanded===p.id" :id="p.id"/></div></div>
            </article>
          </TransitionGroup>
          <PagerBar v-if="filtered.length>pageSize" :page="page" :page-size="pageSize" :total="filtered.length" @change="changePage"/>
        </template>
        <small class="footnote">进度按当前题面统计，模拟通过不计入总进度。点击最高分查看报告。</small>
      </section>
    </div>
    <PracticeDrawer v-if="activeProblem" :problem="activeProblem" @close="drawer=undefined"/>
    <Transition name="toast"><div v-if="toast" class="toast" role="status"><Check :size="18"/>{{ toast }}</div></Transition>
  </div>
</template>

<style scoped>
.actions { gap:12px; margin-top:4px }
.actions > * { min-height:45px; padding-inline:21px; border-radius:24px; font-size:15px }
.actions button:hover svg { transform:rotate(90deg) }
.actions svg,.go svg { transition:transform .32s var(--ease) }
.actions .primary:hover svg,.go:hover svg { transform:translateX(4px) }
.journey { padding:16px; background:var(--surface); box-shadow:var(--shadow); border-radius:18px; border:1px solid var(--line); font-weight:700 }
.journey strong { font:700 17px var(--mono); color:var(--blue) }
.trail { height:8px; border-radius:9px; background:var(--track); margin:12px 0 7px }
.trail span { display:block; height:100%; border-radius:inherit; background:var(--action); transition:width .5s; animation:fill 1s var(--ease) both; transform-origin:left }
@keyframes fill { from { transform:scaleX(0) } }
.shortcuts { border-top:1px dashed var(--edge); display:grid; gap:9px; padding:18px 14px }
.shortcuts small { display:flex; align-items:center; justify-content:space-between }
.shortcuts kbd { order:1; font:12px var(--mono); border:1px solid var(--edge); border-radius:6px; padding:2px 6px; background:var(--surface) }
.density { padding:0; width:40px; flex:none }
.density[aria-pressed=true] { color:var(--blue); background:var(--tint); border-color:var(--blue) }
.compact .line { padding-block:6px }
.compact .text p { max-height:0; opacity:0; margin:0 }
.tools .search { right:auto; left:4px }
.results { margin-bottom:12px; font-size:13px; color:var(--muted) }
.line { display:grid; align-items:center; grid-template-columns:auto minmax(0,1fr) 92px auto auto 83px; gap:16px; padding:13px 22px; transition:padding .25s var(--ease) }
.mobile-id { display:none }
.position { text-align:center; min-width:2em }
.title { gap:8px }
.topic-link { min-width:0; color:var(--ink); scroll-margin-block:100px }
.topic-link:hover { color:var(--blue) }
h3 { font-size:16px }
.text p { max-height:27px; transition:opacity .2s,max-height .25s var(--ease),margin .25s; margin-top:4px; overflow:hidden; text-overflow:ellipsis; white-space:nowrap }
.state span,.record a,.record button { display:flex; gap:5px; align-items:center; white-space:nowrap; font-size:13px; color:var(--muted) }
.state svg,.record svg { width:15px; height:15px }
.record { display:flex; gap:14px; flex-wrap:wrap }
.record:empty { display:none }
.record a { color:var(--ink); font:700 14px var(--mono) }
.record a:hover,.record button { color:var(--blue) }
.record a svg { color:var(--amber) }
.record a small { font:12px sans-serif }
.commands { gap:2px; grid-column:5 }
.go { grid-column:6 }
.passed .state span { color:var(--green) }
.retry .state span,.demo .state span { color:var(--amber) }
.spin { animation:spin 1s linear infinite }
@keyframes spin { to { transform:rotate(360deg) } }
.save[aria-pressed=true] { color:var(--amber) }
.save[aria-pressed=true] svg { animation:mark .4s }
@keyframes mark { 45% { transform:scale(1.4) rotate(10deg) } }
.list-move { transition:transform .36s var(--ease) }
.list-enter-active { animation:enter .3s var(--ease) }
.footnote { display:block; padding:15px; font-size:12px; text-align:center }
.toast { position:fixed; z-index:8; bottom:36px; left:50%; transform:translateX(-50%); padding:12px 21px; color:#fff; background:#132f39; border-radius:14px; display:flex; align-items:center; gap:9px; box-shadow:0 8px 26px #10374230; overflow-wrap:anywhere }
.toast svg { flex:none; color:#77fadc }
.toast-enter-active,.toast-leave-active { transition:opacity .2s, bottom .22s }
.toast-enter-from,.toast-leave-to { opacity:0; bottom:8px }
@media(max-width:1080px) {
  .line { gap:9px; padding:14px; grid-template-columns:auto minmax(0,1fr) 76px auto auto 76px }
  .record { flex-direction:column; gap:3px }
}
@media(max-width:800px) {
  .shortcuts { display:none }
  .journey { display:flex; align-items:center; padding:8px 12px; gap:14px; font-size:13px }
  .journey .row { display:none }
  .trail { margin:0; flex:1 }
  .journey strong { font-size:14px }
}
@media(max-width:640px) {
  .line { grid-template-columns:minmax(0,1fr) auto auto; gap:9px 6px; padding:13px }
  .position { display:none }
  .mobile-id { display:inline }
  .text { grid-column:1/3 }
  .commands { grid-row:1; grid-column:3 }
  .go { grid-column:3 }
  .record { flex-direction:row; gap:6px }
  .record a,.record button,.state span { font-size:12px }
  .commands .icon { width:32px }
  .compact .line { row-gap:0 }
  .tools .search { left:0 }
  .tools .field-icon input:placeholder-shown { padding-right:4px }
  .tools select { width:74px }
  .toast { width:max-content; max-width:90% }
  .title { gap:5px }
  .actions { gap:6px }
  .actions > * { font-size:13px; padding:7px 12px; min-height:37px }
  .density { width:32px }

}
</style>
