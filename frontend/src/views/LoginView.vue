<script setup lang="ts">
import { ref } from 'vue'
import { ArrowRight, Eye, EyeOff, LockKeyhole, UserRound } from '@lucide/vue'
import { ApiError, login, message, sessionMessage } from '../api'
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
    <section class="poster grid-paper">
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
.login { display:grid; grid-template-columns: 52% 48%; min-height:100svh; background:white }
.poster,.entry { display:flex; flex-direction:column; align-items:center; justify-content:center; padding:36px; position:relative }
.poster { padding:94px 30px 72px; border-right:1px solid #d4defb }
.brand { position:absolute; top:42px; left:8%; font-size:25px }
.brand img { width:39px }
.code-art { width:min(93%,580px); filter: drop-shadow(0 18px 16px #4561a51f) }
.caption { text-align:center; margin-top:28px }
h2 { font-size:clamp(28px,2.5vw,38px); letter-spacing:.04em }
.caption p { display:flex; align-items:center; justify-content:center; gap:14px; color:#50638f; font-size:16px; margin-top:14px }
i { background:#677fb7; width:4px; height:4px; border-radius:50% }
.login-form { width:min(100%,380px); display:grid; gap:22px }
.login-form h1 { font-size:32px; margin:0 }
.login-form > p:not(.alert) { color:var(--muted); margin:-12px 0 12px; font-size:15px }
.login-form input,.primary { height:48px }
.login-form input { padding-right:48px }
.field-icon .icon { position:absolute; right:6px }
.primary { margin-top:6px; font-size:16px }
.switch { text-align:center; color:var(--muted); margin-top:4px }
@media(max-width:760px) {
  .login { display:block }
  .poster { padding:18px 6%; flex-direction:row; justify-content:space-between; border:0 }
  .brand { position:static; font-size:21px }
  .brand img { width:32px }
  .caption { display:none }
  .code-art { width:35%; max-width:160px }
  .entry { padding:clamp(40px,10vh,80px) 7% }
}
</style>
