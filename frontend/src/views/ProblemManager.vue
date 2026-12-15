<script setup lang="ts">
import { ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ArrowRight, Clock3, FileCode2, Plus, Search } from '@lucide/vue'
import { query, request, useLoad } from '../api'
import { difficulties, stages } from '../format'
import type { Page, Problem } from '../types'
import RidgeBanner from '../components/RidgeBanner.vue'
import TopicIcon from '../components/TopicIcon.vue'
import PagerBar from '../components/PagerBar.vue'
import LoadState from '../components/LoadState.vue'

const route = useRoute()
const router = useRouter()
const title = ref(String(route.query.title || ''))
const status = ref(String(route.query.status || ''))
const page = Number(route.query.page) || 1

const { data, error, retry } = useLoad(signal => request<Page<Problem>>('/problems' + query({
  title: title.value, status: status.value, page, pageSize: 10,
}), 'GET', undefined, signal))

function navigate(page = 1) {
  router.push({ query: { title: title.value.trim() || undefined, status: status.value || undefined, page } })
}
</script>

<template>
  <div class="stack">
    <RidgeBanner title="题目管理">
      <p>编辑题面、参考答案与用例，管理发布状态。</p>
      <RouterLink class="primary button" to="/problems/new"><Plus />新建题目</RouterLink>
    </RidgeBanner>
    <section class="panel">
      <div class="between panel-head">
        <h2>题目列表 <small v-if="data">{{ data.total }} 道</small></h2>
        <form class="row" @submit.prevent="navigate()">
          <span class="field-icon"><Search />
            <input v-model="title" aria-label="搜索题目" type="search" placeholder="按题目名称搜索" maxlength="200">
          </span>
          <select v-model="status" aria-label="发布状态" @change="navigate()">
            <option value="">全部状态</option>
            <option v-for="(name, key) in stages" :key="key" :value="key">{{ name }}</option>
          </select>
          <button>搜索</button>
          <RouterLink v-if="route.query.title || route.query.status" to="/problems">重置</RouterLink>
        </form>
      </div>
      <LoadState v-if="!data" :error="error" @retry="retry" />
      <template v-else>
        <div v-if="!data.items.length" class="empty">
          <FileCode2 :size="32"/>
          <h2>暂无符合条件的题目</h2>
          <RouterLink v-if="route.fullPath !== '/problems'" to="/problems">查看全部题目</RouterLink>
        </div>
        <RouterLink v-for="p in data.items" :key="p.id" :to="'/problems/'+p.id+'/edit'" class="problem">
          <TopicIcon :title="p.title"/>
          <div class="title">
            <div class="row">
              <h3>{{ p.title }}</h3>
              <span class="badge" :class="p.difficulty === 'EASY' ? 'good' : p.difficulty === 'HARD' ? 'bad' : 'warn'">{{ difficulties[p.difficulty] ?? p.difficulty }}</span>
            </div>
            <p class="muted">{{ p.description }}</p>
          </div>
          <span class="muted row"><Clock3 :size="15" />{{ p.timeLimitMs }} ms</span>
          <span class="badge" :class="{ good:p.status === 'PUBLISHED' }">{{ stages[p.status] }}</span>
          <span class="row action">管理<ArrowRight :size="17" /></span>
        </RouterLink>
        <PagerBar v-if="data.total > data.pageSize || page > 1" v-bind="data" @change="navigate" />
      </template>
    </section>
  </div>
</template>

<style scoped>
.primary { justify-self:start }
.ridge p { max-width:320px; color:var(--subink) }
.field-icon { width:clamp(190px,24vw,340px) }
.problem { padding:21px 26px; display:grid; grid-template-columns:46px 1fr 104px 102px 104px; align-items:center; gap:20px; color:var(--ink); border-bottom:1px solid var(--line); animation:enter .4s both }
.problem:last-child { border:0; border-radius:0 0 20px 20px }
.problem:hover { background:var(--card-wash); color:var(--blue) }
.problem:hover .action { background:var(--tint) }
.problem:hover .action svg { transform:translateX(3px) }
.title { min-width:0 }
.title h3 { font-size:17px }
.title p { white-space:nowrap; text-overflow:ellipsis; overflow:hidden; margin-top:4px }
.problem > .badge { justify-self:start }
.action { color:var(--blue); justify-self:end; padding:7px 12px; border-radius:9px; transition:background .2s }
.action svg { transition:transform .2s }
@media(max-width:1050px) {
  .problem { grid-template-columns:auto 1fr auto auto; padding:17px; gap:14px }
  .problem > .muted { display:none }
  .action { grid-column:4 }
}
@media(max-width:680px) {
  .ridge p { font-size:13px; max-width:52% }
  .problem { padding:16px 14px; gap:10px }
  .problem .topic { width:36px; height:36px }
  .problem .action { font-size:0; padding:0; gap:0 }
  .title .row { gap:6px }
  .title h3 { font-size:15px }
  .title p { font-size:12px }
  .field-icon { width:auto; flex:1; min-width:130px }
  form { width:100% }
}
</style>
