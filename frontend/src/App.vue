<script setup lang="ts">
import { ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { BookOpen, ChartNoAxesColumn, Files, LogOut, Ruler, Plug, ChevronRight } from '@lucide/vue'
import { logout, message, restore, teacher, user } from './api'
import ThemeToggle from './components/ThemeToggle.vue'
import QuickJump from './components/QuickJump.vue'
import LoginView from './views/LoginView.vue'

const route = useRoute()
const router = useRouter()
const ready = ref(false)
const busy = ref(false)
const error = ref('')
const links = [
  { path: '/problems', icon: BookOpen, title: '练习题库', admin: '题目管理' },
  { path: '/submissions', icon: Files, title: '提交记录' },
  { path: '/evaluations', icon: ChartNoAxesColumn, title: '评测历史' },
  { path: '/standards', icon: Ruler, title: '评分标准' },
]
restore().finally(() => ready.value = true)

async function signOut() {
  if (!confirm('确定退出登录？未保存的编辑内容将丢失。' + (teacher.value ? '' : '本标签页的代码草稿也会清除。'))) return
  busy.value = true
  try {
    await logout()
    error.value = ''
    await router.replace('/problems')
  } catch (e) {
    error.value = message(e)
  } finally {
    busy.value = false
  }
}
</script>

<template>
  <div v-if="!ready" class="empty">正在恢复会话…</div>
  <LoginView v-else-if="!user" />
  <div v-else class="shell">
    <header class="app-header">
      <div class="bar">
        <RouterLink class="brand" to="/problems"><img src="/logo.svg" alt="">CodeLens</RouterLink>
        <QuickJump :links="teacher ? [...links, {title:'模型接入',path:'/model-settings'}] : links" />
        <nav aria-label="主导航">
          <RouterLink v-for="link in links" :key="link.path" :to="link.path"
            :class="{ active: route.path.startsWith(link.path) }">
            <component :is="link.icon" :size="19" />
            <span>{{ teacher && link.admin ? link.admin : link.title }}</span><ChevronRight class="nav-tip" :size="15" />
          </RouterLink>
          <RouterLink v-if="teacher" to="/model-settings" active-class="active"><Plug :size="19" /><span>模型接入</span><ChevronRight class="nav-tip" :size="15" /></RouterLink>
        </nav>
        <svg class="rail-waves" aria-hidden="true" viewBox="0 0 224 220" fill="none">
          <path v-for="i in 30" :key="i" :d="'M-10 '+(156+i*2)+' C 80 '+(220-i*4)+' 108 '+(20+i*6)+' 240 '+(75+i*3)" stroke="currentColor" stroke-width=".75"/>
        </svg>
        <ThemeToggle/>
        <div class="account">
          <div class="avatar">{{ Array.from(user.username)[0].toUpperCase() }}</div>
          <div>
            <strong :title="user.username">{{ user.username }}</strong>
            <small>{{ teacher ? '教师' : '学生' }}</small>
          </div>
          <button class="icon" aria-label="退出登录" title="退出登录" :disabled="busy" @click="signOut"><LogOut /></button>
        </div>
      </div>
    </header>
    <main class="wrap page">
      <p v-if="error" class="alert" role="alert">{{ error }}</p>
      <div v-if="route.meta.role && route.meta.role !== user.role" class="empty">
        当前账号无法访问该页面。<RouterLink to="/problems">返回题库</RouterLink>
      </div>
      <RouterView v-else :key="route.fullPath" />
    </main>
  </div>
</template>
