<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import {
  ArrowDown, ArrowRight, ArrowUp, ArrowUpDown, Bookmark, Check, ChevronRight, Circle, CircleCheck,
  CircleDashed, Clock3, Dices, History, LoaderCircle, Mountain, Search, SlidersHorizontal, Trophy, X,
} from '@lucide/vue'
import { message, request, useLoad, user } from '../api'
import { difficulties } from '../format'
import { practiceState, resume } from '../practice'
import type { Exercise } from '../types'
import LoadState from '../components/LoadState.vue'
import PagerBar from '../components/PagerBar.vue'
import PracticeDrawer from '../components/PracticeDrawer.vue'
import SummitScene from '../components/SummitScene.vue'
import TopicIcon from '../components/TopicIcon.vue'

const route = useRoute()
const router = useRouter()
const filters = [
  { key:'all', label:'全部题目', matches: () => true },
  { key:'retry', label:'待攻克', matches: (p: Exercise) => practiceState(p) === 'retry' },
  { key:'new', label:'未开始', matches: (p: Exercise) => !p.attempts },
  { key:'passed', label:'已通过', matches: (p: Exercise) => p.passed },
  { key:'stars', label:'收藏', matches: (p: Exercise) => p.bookmarked },
]
// Restore the student's exact list when returning via browser history.
const previous = history.state?.practice?.user === user.value?.id ? history.state.practice : undefined
const selected = ref(filters.find(f => f.key === (previous?.tab ?? route.query.tab))?.key ?? 'all')
const keyword = ref(String(previous?.keyword ?? route.query.title ?? ''))
const difficulty = ref(String(previous?.difficulty ?? route.query.difficulty ?? ''))
const sort = ref<string>(previous?.sort ?? 'default')
const page = ref<number>(previous?.page ?? 1)
const pageSize = 10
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
const passed = computed(() => exercises.value.filter(p => p.passed).length)
const percentage = computed(() => count.value ? Math.floor(100 * passed.value / count.value) : 0)
const recommendation = computed(() => {
  const open = exercises.value.filter(p => !p.passed && !p.inProgress)
  return open.filter(p => p.attempts).sort((a,b) => (b.lastSubmissionId ?? 0) - (a.lastSubmissionId ?? 0))[0]
    ?? open[0] ?? exercises.value.filter(p => !p.inProgress).sort((a,b) => (a.bestScore ?? -1) - (b.bestScore ?? -1))[0]
})
const filtered = computed(() => {
  const matches = filters.find(f => f.key === selected.value)!.matches
  const text = keyword.value.trim().toLowerCase()
  const rows = exercises.value.filter(p => matches(p) && (!difficulty.value || difficulty.value === p.difficulty)
    && p.title.toLowerCase().includes(text))
  if (sort.value === 'recent') rows.sort((a,b) => (b.lastSubmissionId ?? 0) - (a.lastSubmissionId ?? 0))
  if (sort.value === 'high' || sort.value === 'low') rows.sort((a,b) => {
    if (a.bestScore == null || b.bestScore == null) return Number(a.bestScore == null) - Number(b.bestScore == null)
    return (a.bestScore - b.bestScore) * (sort.value === 'high' ? -1 : 1)
  })
  return rows
})
const visible = computed(() => filtered.value.slice((page.value - 1)*pageSize,page.value*pageSize))
watch([selected, keyword, difficulty, sort], () => { page.value=1 })
watch(filtered, rows => { page.value=Math.min(page.value,Math.max(1,Math.ceil(rows.length/pageSize))) })

watch([selected, keyword, sort, page, difficulty], () => {
  history.replaceState({ ...history.state, practice: {
    user:user.value?.id, tab:selected.value, page:page.value, keyword:keyword.value,
    difficulty:difficulty.value, sort:sort.value,
  } }, '')
})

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
  if (event.key !== '/' || event.metaKey || event.ctrlKey || event.altKey || drawer.value || event.isComposing) return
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
    <section class="land">
      <SummitScene/>
      <div class="intro">
        <div class="row"><h1>练习题库</h1><span class="language">C++17</span></div>
        <div class="journey">
          <div class="between">
            <span class="row"><Mountain :size="17"/> 已通过 <b>{{ passed }}</b> / {{ count }} 题</span>
            <strong>{{ percentage }}%</strong>
          </div>
          <div class="trail" role="progressbar" aria-label="真实判题通过进度" :aria-valuenow="percentage" aria-valuemin="0" aria-valuemax="100">
            <span :style="{ width: percentage+'%' }"/>
          </div>
        </div>
        <div class="row actions">
          <RouterLink v-if="recommendation" class="button primary" :to="resume(recommendation)"
            :title="recommendation.title">
            {{ recommendation.passed ? '再练一题' : recommendation.attempts ? '继续练习' : passed ? '挑战下一题' : '开始练习' }}
            <ArrowRight/>
          </RouterLink>
          <button :disabled="!filtered.some(p => !p.inProgress)" title="从筛选结果中随机选取，优先未通过的题目" @click="shuffle"><Dices/>随机一题</button>
        </div>
      </div>
    </section>
    <section class="panel library">
      <div class="toolbar">
        <div class="segments" role="group" aria-label="练习筛选">
          <button v-for="tab in filters" :key="tab.key" :aria-pressed="selected === tab.key" @click="selected=tab.key">
            <Bookmark v-if="tab.key==='stars'" :size="15"/>{{ tab.label }}
            <span v-if="tab.key==='all' || tab.key==='stars'">{{ exercises.filter(tab.matches).length }}</span>
          </button>
        </div>
        <form class="controls" @submit.prevent="page=1">
          <div class="find">
            <button type="submit" class="icon" aria-label="搜索"><Search/></button>
            <input ref="search" v-model="keyword" aria-label="搜索题目" placeholder="搜索题目" maxlength="200" @keydown.esc="keyword=''">
            <button v-if="keyword" class="icon" type="button" aria-label="清空搜索" @click="keyword='';search?.focus()"><X/></button>
            <kbd v-else>/</kbd>
          </div>
          <div class="level"><SlidersHorizontal :size="15"/>
            <select v-model="difficulty" aria-label="难度筛选">
              <option value="">全部难度</option>
              <option v-for="(name,key) in difficulties" :key="key" :value="key">{{ name }}</option>
            </select>
          </div>
        </form>
      </div>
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
        <div class="grid legend">
          <span>题目</span><span>练习状态</span>
          <button class="link" :aria-pressed="sort==='high'||sort==='low'" title="按最高分排序" @click="sort=sort==='high'?'low':sort==='low'?'default':'high'">最高分
            <component :is="sort==='high'?ArrowDown:sort==='low'?ArrowUp:ArrowUpDown"/>
          </button>
          <button class="link" :aria-pressed="sort==='recent'" aria-label="按最近提交时间排序" title="按最近提交时间排序" @click="sort=sort==='recent'?'default':'recent'">练习记录<component :is="sort==='recent'?ArrowDown:ArrowUpDown"/></button>
          <span>操作</span>
        </div>
        <TransitionGroup name="list" tag="div" class="rows">
          <article v-for="(p,index) in visible" :key="p.id" class="grid exercise" :class="practiceState(p)" :style="{ '--delay': index*35+'ms' }">
            <RouterLink :to="'/problems/'+p.id" class="topic-link">
              <TopicIcon :title="p.title"/>
              <div>
                <div class="row title"><h3>{{ p.title }}</h3>
                  <span class="difficulty" :class="p.difficulty">{{ difficulties[p.difficulty] || p.difficulty }}</span>
                </div>
                <p>{{ p.description }}</p>
              </div>
            </RouterLink>
            <div class="state">
              <span v-if="p.passed"><CircleCheck :size="17"/>已通过</span>
              <span v-else-if="p.inProgress"><LoaderCircle class="spin" :size="16"/>评测中</span>
              <span v-else-if="p.simulatedPass"><CircleCheck :size="17"/>模拟通过</span>
              <span v-else-if="p.attempts"><CircleDashed :size="16"/>{{ p.lastStatus==='FAILED' ? '待重试' : '未通过' }}</span>
              <span v-else><Circle :size="14"/>未开始</span>
            </div>
            <div class="score">
              <RouterLink v-if="p.bestScore !== null" :to="'/evaluations/'+p.bestEvaluationId" title="查看最高分报告"
                :aria-label="p.title+'最高分 '+p.bestScore+(p.simulatedScore ? '（模拟）' : '')+'，查看报告'">
                <Trophy v-if="p.bestScore===100" :size="16"/>
                <b>{{ p.bestScore }}</b><small>{{ p.simulatedScore ? '模拟' : '/ 100' }}</small>
                <i><span :style="{width:p.bestScore+'%'}"/></i>
              </RouterLink>
              <span v-else class="muted">—</span>
            </div>
            <div class="recent" :title="p.lastSubmittedAt ? '最近提交 '+p.lastSubmittedAt.slice(0,16).replace('T',' ') : ''">
              <button v-if="p.lastSubmittedAt" class="link" @click="drawer=p.id" :aria-label="'查看'+p.title+'的练习记录'">
                <History :size="15"/><span>{{ p.attempts }} 次</span><ChevronRight :size="13"/>
              </button>
              <span v-else class="muted">—</span>
            </div>
            <div class="row commands">
              <RouterLink v-if="p.inProgress && p.lastEvaluationId && !['FAILED','PARTIAL','COMPLETED'].includes(p.lastStatus || '')"
                :to="'/evaluations/'+p.lastEvaluationId" class="go">看进度<ArrowRight/></RouterLink>
              <RouterLink v-else class="go" :to="resume(p)" :title="p.lastSubmissionId?'载入上次提交的代码':'打开编辑器'">
                {{ p.passed ? '再练习' : p.attempts ? '继续练习' : '去练习' }}<ArrowRight/>
              </RouterLink>
              <button class="icon save" :aria-label="(p.bookmarked?'取消收藏':'收藏')+p.title" :aria-pressed="p.bookmarked"
                :disabled="saving.has(p.id)" :title="p.bookmarked?'取消收藏':'收藏题目'" @click="bookmark(p)">
                <Bookmark :fill="p.bookmarked?'currentColor':'none'"/>
              </button>
            </div>
          </article>
        </TransitionGroup>
        <PagerBar v-if="filtered.length>pageSize" :page="page" :page-size="pageSize" :total="filtered.length" @change="page=$event"/>
      </template>
    </section>
    <small class="footnote"><Clock3 :size="14"/>进度按当前题面统计，模拟通过不计入总进度。点击最高分查看报告。</small>
    <PracticeDrawer v-if="activeProblem" :problem="activeProblem" @close="drawer=undefined"/>
    <Transition name="toast"><div v-if="toast" class="toast" role="status"><Check :size="18"/>{{ toast }}</div></Transition>
  </div>
</template>

<style scoped>
.practice { --sunlight:#e3f8f1; --jade:#007d72; --subtle:#f7fafb }
:global(html.dark .practice) { --sunlight:#142d41; --jade:#69dfc6; --subtle:#172e3d }
.land { border-radius:24px; background:var(--sunlight); position:relative; isolation:isolate; overflow:hidden; box-shadow:0 6px 24px #113d480a }
.land::after { content:""; position:absolute; inset:0; background:linear-gradient(95deg,var(--sunlight) 23%,color-mix(in srgb,var(--sunlight) 88%,transparent) 34%,transparent 60%); pointer-events:none; box-shadow:inset 0 0 0 1px #11645e16; border-radius:inherit }
.intro { position:relative; z-index:1; padding:clamp(24px,2.3vw,34px) clamp(28px,3.1vw,48px); width:max-content; display:grid; gap:19px }
h1 { font-size:clamp(28px,2.3vw,35px); line-height:1.25; letter-spacing:-.04em }
.language { background:#098b7814; font:700 12px var(--mono); color:var(--jade); border:1px solid #028d7524; border-radius:7px; padding:4px 8px }
.journey { width:clamp(260px,24vw,365px); max-width:100% }
.journey .row { gap:6px; font-size:14px; font-weight:550 }
.journey b { color:var(--jade); font-size:19px; font-weight:800 }
.journey strong { color:var(--jade); font-size:16px }
.trail { margin-top:9px; height:8px; overflow:hidden; border-radius:8px; background:#1569601a; box-shadow:inset 0 1px 2px #2247360b }
.trail span,.score i span { display:block; height:100%; border-radius:inherit; background:linear-gradient(95deg,#007d70,#27cfa0); transform-origin:left; animation:fill .9s cubic-bezier(.22,.81,.25,1) both; transition:width .55s }
@keyframes fill { from { transform:scaleX(0) } }
.actions { gap:12px; margin-top:3px }
.actions .primary { padding-inline:20px }
.actions button { background:var(--surface); border-color:#19625922 }
.actions button:hover svg { transform:rotate(90deg) }
.actions svg,.go svg { transition:transform .32s cubic-bezier(.22,.81,.25,1) }
.actions .primary:hover svg,.go:hover svg { transform:translateX(3px) }
.library { overflow:hidden; border-radius:22px; box-shadow:0 10px 36px #12344107,0 2px 4px #092e3b03 }
.toolbar,.results { padding:19px 25px; display:flex; align-items:center; justify-content:space-between; gap:16px }
.results { padding-top:0; font-size:13px; color:var(--muted) }
.controls,.segments,.find,.level { display:flex; align-items:center; gap:10px }
.segments { gap:3px; white-space:nowrap; flex-shrink:0 }
.segments button { min-height:38px; font-size:14px; gap:6px; color:var(--muted); border:0; border-radius:10px; background:none; padding:7px clamp(9px,.92vw,16px) }
.segments button:hover,.segments button[aria-pressed=true] { background:var(--tint); color:var(--jade) }
.segments button[aria-pressed=true] { font-weight:750 }
.segments button span { font-size:12px; line-height:1; font-weight:750; opacity:.85 }
.segments svg { width:15px }
.controls { min-width:0 }
.find { border:1px solid var(--line); border-radius:11px; padding:1px 6px 1px 1px; gap:0; width:clamp(160px,16vw,270px); flex:1; min-width:0; transition:box-shadow .2s,border-color .2s }
.find:focus-within { border-color:var(--blue); box-shadow:0 0 0 3px #0d988b1a }
.find input,.find input:focus { padding:6px 0; border:0; background:none; box-shadow:none }
.find button { color:var(--muted); width:33px }
.find kbd { border:1px solid var(--line); border-radius:5px; padding:1px 6px; font:12px var(--mono); background:var(--subtle); color:var(--muted); margin-right:4px }
.level { position:relative; flex:none }
.level svg { position:absolute; left:12px; color:var(--muted); pointer-events:none }
.level select { font-size:13px; padding:7px 9px 7px 33px; min-height:39px; border-color:var(--line) }
.grid { display:grid; grid-template-columns:minmax(210px,1fr) minmax(97px,13%) minmax(100px,14%) minmax(104px,14%) 151px; padding:0 30px; align-items:center; gap:12px }
.legend { background:var(--subtle); color:var(--muted); font-size:13px; font-weight:600; border-block:1px solid var(--line); min-height:43px }
.legend span:last-child { padding-left:29px }
.legend button { justify-self:start; color:inherit; gap:6px }
.legend button svg { width:14px }
.legend button[aria-pressed=true] { color:var(--blue) }
.legend button { white-space:nowrap }
.exercise { min-height:88px; position:relative; border-bottom:1px solid var(--line); transition:background .2s,transform .32s; padding-block:17px }
.exercise:last-child { border-bottom:none }
.exercise::before { content:''; position:absolute; left:0; top:25%; bottom:25%; width:3px; background:var(--blue); transform:scaleY(0); transition:transform .25s; border-radius:0 6px 6px 0 }
.exercise:hover,.exercise:focus-within { background:var(--subtle) }
.exercise:hover::before,.exercise:focus-within::before { transform:scaleY(1) }
.exercise > * { animation:enter .42s var(--delay) backwards }
.exercise .save { transition:transform .2s,color .2s }
.list-move { transition:transform .35s ease }
.list-enter-active { animation:enter .24s both }
.topic-link { display:flex; gap:17px; align-items:center; min-width:0; color:var(--ink) }
.topic-link:hover { color:var(--blue) }
.topic-link .topic { transition:transform .35s cubic-bezier(.2,1.2,.3,1.4) }
.exercise:hover .topic { transform:rotate(-5deg) scale(1.06) }
.topic-link > div { min-width:0 }
.title { gap:9px }
h3 { font-size:16px; font-weight:750 }
.topic-link p { white-space:nowrap; text-overflow:ellipsis; overflow:hidden; font-size:13px; font-weight:500; color:var(--muted); margin-top:4px }
.difficulty { border-radius:6px; color:var(--muted); padding:1px 7px; line-height:19px; font-size:11px; background:var(--paper) }
.EASY { background:#19c58a16; color:var(--green) }
.MEDIUM { background:#f4a4311f; color:var(--amber) }
.HARD { background:#fa5b661a; color:var(--red) }
.state span { display:inline-flex; gap:7px; align-items:center; vertical-align:middle; font-size:13px; font-weight:600; color:var(--muted) }
.state svg { color:#a9bbc3; stroke-width:2.25 }
.passed .state span,.passed .state svg { color:var(--green) }
.passed .state svg { fill:var(--green); stroke:var(--surface) }
.retry .state span,.retry .state svg,.demo .state span,.demo .state svg { color:var(--amber) }
.pending .state span,.pending .state svg { color:var(--blue) }
.spin { animation:spinning 1s linear infinite }
@keyframes spinning { to { transform:rotate(360deg) } }
.score a { width:max-content; min-width:76px; color:var(--ink); display:block }
.score a:hover { color:var(--blue) }
.score b { font-size:18px; font-weight:800; letter-spacing:-.03em }
.score svg { color:#eea72f; vertical-align:-1px; margin-right:5px; fill:#ffcf534f }
.score small { margin-left:5px; font-size:11px }
.score i { display:block; width:80px; height:4px; border-radius:3px; background:var(--line); margin-top:5px }
.retry .score i span { background:linear-gradient(90deg,#e6a341,#ffc56c) }
.recent button { display:flex; gap:5px; color:var(--muted); font-size:13px }
.recent button svg { width:15px }
.recent button svg:last-child { width:12px }
.commands { justify-content:space-between; gap:6px; flex-wrap:nowrap }
.go { display:inline-flex; justify-content:center; align-items:center; gap:7px; font-size:13px; min-width:96px; height:37px; border-radius:10px; background:var(--tint) }
.go:hover { background:#00796e; color:white }
.go svg { width:15px }
.passed .go { background:none; border:1px solid var(--line); color:var(--muted) }
.passed .go:hover { color:var(--jade); border-color:var(--jade) }
.save { color:#8ba1aa }
.save:hover { transform:translateY(-2px) }
.save[aria-pressed=true] { color:#e7a12f }
.save[aria-pressed=true] svg { animation:mark .4s }
@keyframes mark { 40% { transform:scale(1.3) rotate(10deg) } }
.footnote { display:flex; justify-content:center; gap:6px; align-items:baseline; font-size:12px; margin-top:-7px }
.footnote svg { flex:none; align-self:center }
.toast { position:fixed; z-index:8; bottom:36px; left:50%; transform:translateX(-50%); padding:12px 21px; color:#fff; background:#132f39; border-radius:14px; display:flex; align-items:center; gap:9px; box-shadow:0 8px 26px #10374230; overflow-wrap:anywhere }
.toast svg { flex:none; color:#77fadc }
.toast-enter-active,.toast-leave-active { transition:opacity .2s, bottom .22s }
.toast-enter-from,.toast-leave-to { opacity:0; bottom:8px }
@media(max-width:1130px) {
  .toolbar { padding:17px; gap:10px }
  .segments button { padding-inline:8px }
  .grid { padding-inline:18px; gap:7px; grid-template-columns:minmax(176px,1fr) 85px 93px 82px 135px }
  .topic-link { gap:10px }
  .intro { padding-left:26px }
}
@media(max-width:850px),(min-width:961px) and (max-width:1020px) {
  .toolbar { flex-wrap:wrap }
  .controls { width:100% }
  .grid { grid-template-columns:minmax(165px,1fr) 84px 85px 78px 119px; gap:5px }
  .go { min-width:82px; gap:3px }
  .commands { gap:0 }
}
@media(max-width:700px) {
  .exercise > .commands { animation:none }
  .land { border-radius:19px }
  .land .landscape { width:116%; right:-21% }
  .land::after { background:linear-gradient(90deg,var(--sunlight) 5%,transparent 86%) }
  .intro { padding:21px; gap:13px }
  .journey { width:215px }
  .actions { gap:7px }
  .actions > * { font-size:13px; padding:7px 12px; min-height:36px }
  .segments { width:100%; justify-content:space-between; gap:1px; overflow:auto }
  .segments button { font-size:13px; padding-inline:7px; flex-shrink:0 }
  .segments button span { display:none }
  .library { border-radius:17px }
  .toolbar { padding:12px 13px 15px }
  .results { padding-inline:16px }
  .grid { grid-template-columns:minmax(0,1fr) auto 111px; gap:8px 12px; padding:16px }
  .legend { grid-template-columns:1fr auto auto; padding-block:0; gap:16px }
  .legend span:not(:first-child) { display:none }
  .topic-link { grid-column:1 / 3; min-width:0 }
  .topic-link .topic { width:38px; height:38px; border-radius:12px }
  .title { gap:6px }
  h3 { font-size:15px }
  .topic-link p { font-size:12px }
  .state { grid-column:1; grid-row:2; margin-top:4px }
  .state span { font-size:12px; gap:4px }
  .score { grid-column:3; grid-row:1; text-align:right }
  .score a { min-width:0 }
  .score small { margin-left:3px }
  .score i { width:62px; margin-left:auto }
  .recent { grid-column:2; grid-row:2 }
  .commands { grid-column:3; grid-row:2; gap:3px; justify-self:end }
  .go { min-width:78px; min-height:35px }
  .save { position:absolute; top:16px; right:12px }
  .score { padding-right:36px; justify-self:end; white-space:nowrap }
  .recent > span { display:none }
  .footnote { font-size:11px; padding-inline:4px }
  .toast { width:max-content; max-width:90% }
}
@media(max-width:500px) {
  .land .landscape { width:140%; right:-25%; top:0; height:85% }
  .land { background:linear-gradient(180deg,var(--sunlight) 62%,var(--surface) 90%) }
  .land::after { background:linear-gradient(90deg,var(--sunlight) 4%,color-mix(in srgb,var(--sunlight) 78%,transparent) 38%,transparent 76%),linear-gradient(0deg,var(--surface) 15%,transparent 42%) }
  .intro { padding:19px; gap:14px; width:100% }
  h1 { font-size:24px }
  .journey { width:53%; min-width:150px }
  .journey .row { font-size:12px; gap:4px }
  .journey .between { gap:4px }
  .journey strong { font-size:13px }
  .journey b { font-size:16px }
  .trail { height:6px; margin-top:6px }
  .actions > * { flex:1 }
  .segments button { padding-inline:5px }
  .segments svg { display:none }
  .commands { position:static }
  .results { gap:4px; padding:0 14px 12px }
}
</style>
