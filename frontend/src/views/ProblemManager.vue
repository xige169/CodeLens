<script setup lang="ts">
import { ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ArrowRight, FileCode2, Plus, Search, Layers, PencilLine, Radio, Archive, History, ChevronDown } from '@lucide/vue'
import { query, request, useLoad } from '../api'
import { difficulties, stages } from '../format'
import type { Page, Problem } from '../types'
import TrailHead from '../components/TrailHead.vue'
import ProblemPeek from '../components/ProblemPeek.vue'
import PagerBar from '../components/PagerBar.vue'
import LoadState from '../components/LoadState.vue'

const route = useRoute()
const router = useRouter()
const title = ref(String(route.query.title || ''))
const status = ref(String(route.query.status || ''))
const expanded = ref<number>()
const groups = [
  {key:'', title:'全部题目', icon:Layers}, {key:'DRAFT', title:stages.DRAFT, icon:PencilLine},
  {key:'PUBLISHED', title:stages.PUBLISHED, icon:Radio}, {key:'OFFLINE', title:stages.OFFLINE, icon:Archive},
]
const page = Number(route.query.page) || 1

const { data, error, retry } = useLoad(signal => request<Page<Problem>>('/problems' + query({
  title: title.value, status: status.value, page, pageSize: 20,
}), 'GET', undefined, signal))

function navigate(page = 1) {
  router.push({ query: { title: title.value.trim() || undefined, status: status.value || undefined, page } })
}
</script>

<template>
  <div class="stack">
    <TrailHead title="题目管理">

      <RouterLink class="primary button" to="/problems/new"><Plus />新建题目</RouterLink>
    </TrailHead>
    <div class="collection">
      <aside class="side">
        <div class="rail" role="group" aria-label="发布状态">
          <button v-for="group in groups" :key="group.key" :aria-pressed="status===group.key" @click="status=group.key;navigate()">
            <component :is="group.icon"/>{{ group.title }}
          </button>
        </div>
        <RouterLink class="follow row" to="/submissions?triage=1"><History :size="17"/>教学跟进<ArrowRight :size="15"/></RouterLink>
      </aside>
      <section class="index">
        <form class="tools" @submit.prevent="navigate()">
          <span class="field-icon"><Search/>
            <input v-model="title" aria-label="搜索题目" type="search" placeholder="按题目名称搜索" maxlength="200">
          </span>
          <button>搜索</button>
          <RouterLink v-if="route.query.title || route.query.status" to="/problems">重置</RouterLink>
          <small v-if="data">共 {{ data.total }} 道</small>
        </form>
        <LoadState v-if="!data" :error="error" @retry="retry" />
        <template v-else>
          <div v-if="!data.items.length" class="empty">
            <FileCode2 :size="32"/>
            <h2>暂无符合条件的题目</h2>
            <RouterLink v-if="route.fullPath !== '/problems'" to="/problems">查看全部题目</RouterLink>
          </div>
          <div v-else class="sheet">
            <article v-for="(p,i) in data.items" :key="p.id" :class="{opened:expanded===p.id}" @keydown.esc="expanded=undefined">
              <div class="problem">
                <span class="position">{{ String((page-1)*data.pageSize+i+1).padStart(2,'0') }}</span>
                <RouterLink class="title" :to="'/problems/'+p.id+'/edit'">
                  <div class="row">
                    <h3>{{ p.title }}</h3>
                    <span class="badge" :class="p.difficulty === 'EASY' ? 'good' : p.difficulty === 'HARD' ? 'bad' : 'warn'">{{ difficulties[p.difficulty] ?? p.difficulty }}</span>
                  </div>
                  <p v-if="expanded!==p.id" class="muted">{{ p.description }}</p>
                </RouterLink>
                <span class="version">v{{ p.revision }}</span>
                <span class="state" :class="p.status">{{ stages[p.status] }}</span>
                <div class="row operations">
                  <RouterLink class="icon" :to="{path:'/evaluations',query:{problemId:p.id}}" :aria-label="p.title+'评测历史'" title="本题评测历史"><History/></RouterLink>
                  <button class="icon open" :aria-label="'速览'+p.title" title="速览题面" :aria-expanded="expanded===p.id" @click="expanded=expanded===p.id?undefined:p.id"><ChevronDown/></button>
                </div>
                <RouterLink :to="'/problems/'+p.id+'/edit'" class="go">管理<ArrowRight/></RouterLink>
              </div>
              <div class="fold"><div><ProblemPeek v-if="expanded===p.id" :id="p.id"/></div></div>
            </article>
          </div>
          <PagerBar v-if="data.total > data.pageSize || page > 1" v-bind="data" @change="navigate" />
        </template>
      </section>
    </div>
  </div>
</template>

<style scoped>
.primary { border-radius:24px; padding-inline:22px }
.follow { border-top:1px dashed var(--edge); padding:17px 16px }
.follow svg:last-child { margin-left:auto }
.problem { padding:13px 21px; display:grid; grid-template-columns:auto minmax(0,1fr) auto 76px auto 74px; align-items:center; gap:18px }
.title { color:var(--ink) }
.title:hover { color:var(--blue) }
.title h3 { font-size:16px }
.title p { white-space:nowrap; text-overflow:ellipsis; overflow:hidden; margin-top:4px }
.version { color:var(--muted); font:13px var(--mono) }
.state { color:var(--muted); font-size:13px }
.state::before { content:''; display:inline-block; width:7px; height:7px; border-radius:50%; margin-right:7px; background:currentColor }
.PUBLISHED { color:var(--green) }
.DRAFT { color:var(--amber) }
.operations { gap:1px }
.tools small { margin-inline:6px }
@media(max-width:920px) {
  .problem { gap:10px; padding:14px }
  .version { display:none }
  .problem { grid-template-columns:auto minmax(0,1fr) 64px auto 57px }
}
@media(max-width:800px) { .follow { display:none } }
@media(max-width:620px) {
  .problem { grid-template-columns:minmax(0,1fr) auto auto }
  .title { grid-column:1/3 }
  .position,.tools small { display:none }
  .operations { grid-column:3; grid-row:1 }
  .version { display:block; grid-column:1 }
  .go { grid-column:3 }
  .title .row { gap:6px }
  .title h3 { font-size:15px }
}
</style>
