<script setup lang="ts">
import { ref } from 'vue'
import { ArrowRight, Eye, EyeOff, LockKeyhole, UserRound, SquareTerminal, ChartNoAxesColumn, ScanSearch } from '@lucide/vue'
import { ApiError, login, message, sessionMessage } from '../api'
import Breeze from '../components/Breeze.vue'
import SceneToggle from '../components/SceneToggle.vue'
import ThemeToggle from '../components/ThemeToggle.vue'
import { scenePaused as paused } from '../scene'

const signal = ref(0)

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
  <main class="login" :class="{ paused }">
    <div class="valley" aria-hidden="true">
      <Breeze/>
      <i v-if="signal && !paused" :key="signal" class="signal"/>
    </div>
    <header>
      <div class="brand"><img src="/logo.svg" alt="">CodeLens</div>
      <div class="scene-controls"><SceneToggle/><ThemeToggle/></div>
    </header>
    <section class="caption">
      <h2>代码智能评测系统</h2>
      <p><SquareTerminal/>编译测试<i/><ChartNoAxesColumn/>多维评分<i/><ScanSearch/>错误诊断</p>
    </section>
    <section class="entry">
      <form class="login-form" @submit.prevent="submit" @focusin="signal++">
        <div :key="String(registering)" class="greeting">
          <h1>{{ registering ? '创建学生账号' : '欢迎回来' }}
            <svg viewBox="0 0 32 32" aria-hidden="true">
              <path d="M5 14 8 3M13 19 25 7M18 26 29 24" fill="none" stroke="currentColor" stroke-width="4" stroke-linecap="round"/>
            </svg>
          </h1>
          <p>{{ registering ? '注册后将自动登录，进入练习题库。' : '使用学生或教师账号登录 CodeLens' }}</p>
        </div>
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
.login { min-height:100svh; position:relative; isolation:isolate; display:flex; align-items:center; justify-content:flex-end; padding:94px clamp(56px,9vw,190px) 68px; overflow:hidden; background:var(--paper) }
.valley { position:absolute; inset:0 0 -9%; z-index:-1; container-type:size; background:var(--valley) 22.5% 26.4% / cover; animation:arrive 1.5s var(--ease) }
/* The horizontal crop is anchored at the antenna. Account for vertical cover cropping. */
.signal { position:absolute; left:22.5%; top:calc(26.4% + max(15.1cqh,8.5cqw)); translate:-50% -50%; border-radius:50%; background:#fff7bd; width:max(1.5cqh,.84cqw); aspect-ratio:1; box-shadow:0 0 15px 6px #ffad26; animation:light 1s both }
.signal::after { content:""; position:absolute; inset:-3px; border:1px solid #fffbea; border-radius:50%; animation:ripple 1s ease-out both }
@keyframes light { 0%,100% { opacity:0 } 22% { opacity:1 } }
@keyframes ripple { to { transform:scale(4); opacity:0 } }
@keyframes arrive { from { transform:scale(1.04) } }
.paused .valley { animation-play-state:paused }
header { position:absolute; top:clamp(24px,4.4vh,60px); inset-inline:4.5%; display:flex; justify-content:space-between; align-items:center }
.scene-controls { display:flex; align-items:center; gap:9px }
.scene-controls :deep(button) { color:var(--ink); width:42px; height:42px; background:color-mix(in srgb,var(--surface) 60%,transparent); backdrop-filter:blur(10px); border:1px solid color-mix(in srgb,var(--surface) 80%,transparent); border-radius:50% }
.scene-controls :deep(button:hover) { background:var(--surface) }
.brand { font-size:29px; gap:11px }
.brand img { width:49px }
.caption { position:absolute; bottom:73.5%; left:9%; animation:enter .7s var(--ease) both }
.caption h2 { font-size:clamp(36px,min(3.65vw,6.8vh),76px); letter-spacing:.035em; font-weight:850; line-height:1.32; color:var(--ink) }
.caption p { display:flex; gap:.48em; align-items:center; margin-top:.65em; font-size:clamp(15px,1.22vw,23px); font-weight:600; letter-spacing:.045em; color:var(--subink) }
.caption svg { width:1.25em; height:1.25em; stroke-width:2.2 }
.caption i { height:.85em; width:1px; background:currentColor; opacity:.4; margin:0 .65em }
.entry { width:clamp(400px,32vw,486px); max-width:100%; padding:clamp(35px,3vw,52px); border-radius:30px; background:color-mix(in srgb,var(--surface) 94%,transparent); backdrop-filter:blur(24px); border:1px solid color-mix(in srgb,var(--surface) 80%,transparent); box-shadow:0 18px 60px #0b394a30,0 4px 12px #0737440a; animation:enter .66s var(--ease) both }
.login-form { display:grid; gap:22px }
.greeting { animation:enter .48s var(--ease); margin-bottom:9px }
h1 { font-size:32px; width:fit-content; position:relative }
h1 svg { color:#f79530; width:26px; position:absolute; left:calc(100% + 6px); top:-4px; animation:flash .65s .3s var(--ease) backwards }
@keyframes flash { from { opacity:0; transform:translate(-8px,8px) scale(.3) } }
.greeting p { margin-top:8px; font-size:15px; color:var(--muted) }
.login-form input,.primary { height:51px }
.login-form input { padding-right:45px; font-size:15px; border-radius:13px }
.field-icon .icon { position:absolute; right:8px }
.primary { margin-top:6px; font-size:16px; border-radius:14px; gap:11px }
.primary svg { transition:transform .32s var(--ease) }
.primary:hover svg { transform:translateX(5px) }
.switch { text-align:center; color:var(--muted) }
.switch button { margin-left:3px }
@media(min-aspect-ratio:2/1) {
  .caption h2 { font-size:clamp(36px,6vh,76px) }
  .caption p { font-size:clamp(14px,2.2vh,22px) }
}
@media(max-width:1100px) {
  .login { padding-inline:5% }
  .entry { width:370px; padding:32px }
  .caption { left:6% }
}
@media(max-width:830px), (max-aspect-ratio:4/5) {
  .login { padding:0; flex-direction:column; justify-content:flex-start; background:var(--surface) }
  .valley { position:relative; flex:none; width:100%; height:clamp(245px,45svh,480px); bottom:auto; background-position:22.5% 61% }
  .signal { top:calc(61% - max(19.5cqh,10.97cqw)) }
  header { top:18px; inset-inline:5% }
  .brand { font-size:22px; gap:7px }
  .brand img { width:37px }
  .caption { display:none }
  .entry { background:var(--surface); padding:30px 7% 36px; border:0; width:100%; margin-top:-25px; box-shadow:none; border-radius:26px 26px 0 0 }
  .login-form { max-width:420px; margin:auto; gap:18px }
  .greeting { margin-bottom:3px }
  .greeting p { font-size:14px; margin-top:5px }
  h1 { font-size:27px }
  .login-form input { font-size:16px }
}
</style>
