<script setup lang="ts">
import { ref } from 'vue'
import { ArrowRight, Eye, EyeOff, LockKeyhole, UserRound } from '@lucide/vue'
import { ApiError, login, message, sessionMessage } from '../api'
import FlowLines from '../components/FlowLines.vue'
import CodeArt from '../components/CodeArt.vue'

const registering = ref(false)
const username = ref('')
const password = ref('')
const show = ref(false)
const busy = ref(false)
const error = ref('')

function switchMode() {
  registering.value = !registering.value
  sessionMessage.value = password.value = error.value = ''
  show.value = false
}

async function submit() {
  if (!username.value.trim() || !password.value.trim()) {
    error.value = '用户名和密码不能为空'
    return
  }
  if (new TextEncoder().encode(password.value).length > 72) {
    error.value = '密码不能超过 72 个 UTF-8 字节'
    return
  }
  busy.value = true
  error.value = ''
  try {
    await login(username.value, password.value, registering.value)
  } catch (e) {
    error.value = e instanceof ApiError && e.status === 409 ? '用户名已被注册，请更换或直接登录' : message(e)
  } finally {
    busy.value = false
  }
}
</script>

<template>
  <main class="login">
    <section class="poster">
      <FlowLines/>
      <div class="brand"><img src="/logo.svg" alt="">CodeLens</div>
      <CodeArt />
      <div class="caption">
        <h2>代码智能评测系统</h2>
        <p>编译测试 <i/> 多维评分 <i/> 错误诊断</p>
      </div>
    </section>
    <section class="entry">
      <form class="login-form" @submit.prevent="submit">
        <h1>{{ registering ? '创建学生账号' : '欢迎回来' }}</h1>
        <p>{{ registering ? '注册后将自动登录，进入练习题库。' : '使用学生或教师账号登录 CodeLens' }}</p>
        <label>用户名
          <span class="field-icon">
            <UserRound />
            <input v-model="username" autocomplete="username" maxlength="64" placeholder="请输入用户名" required>
          </span>
        </label>
        <label>密码
          <span class="field-icon">
            <LockKeyhole />
            <input v-model="password" :type="show ? 'text' : 'password'" required minlength="8" maxlength="72"
              :autocomplete="registering ? 'new-password' : 'current-password'"
              :placeholder="registering ? '至少 8 个字符，最多 72 字节' : '请输入密码'">
            <button type="button" class="icon" :aria-label="show ? '隐藏密码' : '显示密码'" @click="show = !show">
              <EyeOff v-if="show"/><Eye v-else/>
            </button>
          </span>
        </label>
        <p v-if="error || sessionMessage" class="alert" role="alert">{{ error || sessionMessage }}</p>
        <button class="primary" :disabled="busy">{{ busy ? '请稍候…' : registering ? '注册并登录' : '登录' }}<ArrowRight /></button>
        <div class="switch">
          {{ registering ? '已有账号？' : '还没有账号？' }}
          <button class="link" type="button" :disabled="busy" @click="switchMode">{{ registering ? '返回登录' : '学生注册' }}</button>
        </div>
      </form>
    </section>
  </main>
</template>

<style scoped>
.login { display:grid; grid-template-columns:1.05fr 1fr; min-height:100svh; background:var(--surface) }
.poster,.entry { display:flex; flex-direction:column; align-items:center; justify-content:center; padding:36px; position:relative }
.poster { padding:92px 0 82px; color:#effffc; overflow:hidden; background:radial-gradient(ellipse at 47% 48%,#136364,transparent 59%),linear-gradient(145deg,#102737,#0c333f) }
.flow { color:#46e6c546; width:185%; left:-50%; height:64%; top:16%; transform:rotate(-10deg) }
.brand { position:absolute; top:42px; left:8%; font-size:26px }
.brand img { width:43px }
.code-art { width:min(93%,580px) }
.caption { text-align:center; margin-top:30px; z-index:1 }
h2 { font-size:clamp(26px,2.4vw,40px); letter-spacing:.04em }
.caption p { display:flex; align-items:center; justify-content:center; gap:15px; color:#bae6dc; font-size:16px; margin-top:14px }
i { background:#6ceccd; width:5px; height:5px; border-radius:50% }
.login-form { width:min(100%,386px); display:grid; gap:23px; animation:enter .5s ease-out }
.login-form h1 { font-size:34px }
.login-form > p:not(.alert) { color:var(--muted); margin:-14px 0 14px; font-size:15px }
.login-form input,.primary { height:50px }
.login-form input { padding-right:48px }
.field-icon .icon { position:absolute; right:6px }
.primary { margin-top:6px; font-size:16px }
.switch { text-align:center; color:var(--muted); margin-top:4px }
@media(max-width:760px) {
  .login { display:block }
  .poster { padding:18px 6%; flex-direction:row; justify-content:space-between }
  .brand { position:static; font-size:21px }
  .caption { display:none }
  .code-art { width:39%; max-width:165px }
  .entry { padding:clamp(40px,8vh,74px) 7% }
}
</style>
