<script setup lang="ts">
import { ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ArrowRight, Clock3, Cpu, FileCode2, Plus, Search } from '@lucide/vue'
import { query, request, teacher, useLoad } from '../api'
import { difficulties, stages } from '../format'
import type { Page, Problem } from '../types'
import CodeArt from '../components/CodeArt.vue'
import PagerBar from '../components/PagerBar.vue'
import LoadState from '../components/LoadState.vue'

const route = useRoute()
const router = useRouter()
const title = ref(String(route.query.title || ''))
const status = ref(teacher.value ? String(route.query.status || '') : '')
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
    <section class="panel grid-paper hero">
      <div>
        <span class="language">C++17</span>
        <h1>{{ teacher ? '题目管理' : '练习题库' }}</h1>
        <p>{{ teacher ? '编辑题面、参考答案与测试用例，管理题目发布状态。' : '选择题目，提交代码，查看分项得分与修改建议。' }}</p>
      </div>
      <CodeArt />
    </section>
    <section class="panel">
      <div class="between panel-head">
        <form class="row" @submit.prevent="navigate()">
          <span class="field-icon"><Search />
            <input v-model="title" aria-label="搜索题目" type="search" placeholder="按题目名称搜索" maxlength="200">
          </span>
          <select v-if="teacher" v-model="status" aria-label="发布状态" @change="navigate()">
            <option value="">全部状态</option>
            <option v-for="(name, key) in stages" :key="key" :value="key">{{ name }}</option>
          </select>
          <button>搜索</button>
          <RouterLink v-if="route.query.title || route.query.status" to="/problems">重置</RouterLink>
        </form>
        <RouterLink v-if="teacher" class="primary button" to="/problems/new"><Plus />新建题目</RouterLink>
        <span v-else-if="data" class="muted">共 {{ data.total }} 道题目</span>
      </div>
      <LoadState v-if="!data" :error="error" @retry="retry" />
      <template v-else>
        <div v-if="!data.items.length" class="empty">
          <FileCode2 :size="32"/>
          <h2>暂无符合条件的题目</h2>
          <RouterLink v-if="route.fullPath !== '/problems'" to="/problems">查看全部题目</RouterLink>
        </div>
        <RouterLink v-for="p in data.items" :key="p.id" :to="teacher ? '/problems/'+p.id+'/edit' : '/problems/'+p.id" class="problem">
          <span class="number mono">#{{ String(p.id).padStart(3,'0') }}</span>
          <div class="title">
            <div class="row">
              <h3>{{ p.title }}</h3>
              <span class="badge" :class="p.difficulty === 'EASY' ? 'good' : p.difficulty === 'HARD' ? 'bad' : 'warn'">{{ difficulties[p.difficulty] ?? p.difficulty }}</span>
            </div>
            <p class="muted">{{ p.description }}</p>
          </div>
          <template v-if="teacher">
            <span class="muted">版本 {{ p.revision }}</span>
            <span class="badge" :class="{ good:p.status === 'PUBLISHED' }">{{ stages[p.status] }}</span>
          </template>
          <template v-else>
            <span class="muted row"><Clock3 :size="15" />{{ p.timeLimitMs }} ms</span>
            <span class="muted row"><Cpu :size="15" />{{ p.memoryMb }} MB</span>
          </template>
          <span class="row action">{{ teacher ? '管理' : '去练习' }}<ArrowRight :size="17" /></span>
        </RouterLink>
        <PagerBar v-if="data.total > data.pageSize || page > 1" v-bind="data" @change="navigate" />
      </template>
    </section>
  </div>
</template>

<style scoped>
.hero { padding:30px 38px; position:relative; overflow:hidden; border-color:#dae3fa; display:flex; align-items:center }
.language { font:600 13px var(--mono); color:var(--blue) }
.hero h1 { margin:5px 0 }
.hero p { color:#526387 }
.hero svg { position:absolute; right:5%; width:230px }
.field-icon { width:clamp(180px,25vw,320px) }
.problem { padding:19px 26px; display:grid; grid-template-columns:60px 1fr 100px 100px 90px; align-items:center; gap:22px; color:var(--ink); border-bottom:1px solid var(--line); transition:background .2s }
.problem:last-child { border-bottom:0; border-radius:0 0 16px 16px }
.problem:hover { background:#f7faff; color:var(--blue) }
.number { color:var(--muted) }
.title { min-width:0 }
.title h3 { font-size:16px; overflow-wrap:anywhere }
.title p { white-space:nowrap; text-overflow:ellipsis; overflow:hidden; margin-top:5px }
.problem > .badge { justify-self:start }
.action { color:var(--blue); justify-self:end; font-weight:600 }
@media(max-width:850px) {
  .hero svg { width:210px; right:2% }
  .problem { grid-template-columns:42px 1fr auto auto; padding:16px; gap:12px }
  .problem > .muted { display:none }
  .problem .action { grid-column:4 }
}
@media(max-width:660px) {
  .hero { padding:20px }
  .hero svg { width:135px; top:0 }
  .hero p { font-size:13px; margin-top:12px }
  .problem { grid-template-columns:1fr auto auto }
  .problem .action { grid-column:3; font-size:0; gap:0 }
  .number { display:none }
  .field-icon { width:min(60vw,245px) }
}
</style>
