<script setup lang="ts">
import { ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { BookOpen, ChartNoAxesColumn, Files, LogOut, Ruler, Plug } from '@lucide/vue'
import { logout, message, restore, teacher, user } from './api'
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
  if (!confirm('确定退出登录？未保存的编辑内容将丢失。')) return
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
  <template v-else>
    <header class="app-header">
      <div class="wrap bar">
        <RouterLink class="brand" to="/problems"><img src="/logo.svg" alt="">CodeLens</RouterLink>
        <nav>
          <RouterLink v-for="link in links" :key="link.path" :to="link.path"
            :class="{ active: route.path.startsWith(link.path) }">
            <component :is="link.icon" :size="17" />
            {{ teacher && link.admin ? link.admin : link.title }}
          </RouterLink>
          <RouterLink v-if="teacher" to="/model-settings" active-class="active"><Plug :size="17" />模型接入</RouterLink>
        </nav>
        <div class="account">
          <div class="avatar">{{ Array.from(user.username)[0].toUpperCase() }}</div>
          <div>
            <strong :title="user.username">{{ user.username }}</strong>
            <small>{{ teacher ? '教师' : '学生' }} · #{{ user.id }}</small>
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
  </template>
</template>
