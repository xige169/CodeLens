<script setup lang="ts">
import { computed, onBeforeUnmount, ref, watch } from 'vue'
import { onBeforeRouteLeave } from 'vue-router'
import { Cable, Eye, EyeOff, KeyRound, LockKeyhole, Save, Server, Trash2 } from '@lucide/vue'
import { ApiError, message, request, useLoad } from '../api'
import FieldTitle from '../components/FieldTitle.vue'
import LoadState from '../components/LoadState.vue'

type Mode = 'MOCK' | 'ONLINE'
interface Settings {
  revision: number
  mode: Mode
  baseUrl: string
  model: string
  hasKey: boolean
}

const path = '/model-settings'
const mode = ref<Mode>('MOCK')
const baseUrl = ref('')
const model = ref('')
const key = ref('')
const visible = ref(false)
const storedKey = ref('')
let timer: ReturnType<typeof setTimeout> | undefined
function hideKey() {
  clearTimeout(timer)
  visible.value = false
  storedKey.value = ''
}
function onVisibilityChange() {
  if (document.hidden) hideKey()
}
document.addEventListener('visibilitychange', onVisibilityChange)
onBeforeUnmount(() => {
  document.removeEventListener('visibilitychange', onVisibilityChange)
  hideKey()
})
watch(baseUrl, () => {
  hideKey()
  key.value = ''
}, { flush: 'sync' })
const busy = ref('')
const failure = ref('')
const result = ref('')
const connection = ref<'untested' | 'passed' | 'failed'>('untested')
const conflict = ref(false)
function populate(value: Settings) {
  hideKey()
  conflict.value = false
  connection.value = 'untested'
  mode.value = value.mode
  baseUrl.value = value.baseUrl
  model.value = value.model
  key.value = ''
  return value
}
const { data, error, retry } = useLoad(async signal =>
  populate(await request<Settings>(path, 'GET', undefined, signal)))
const address = computed(() => baseUrl.value.trim().replace(/\/+$/, ''))
const reuse = computed(() => data.value?.hasKey && address.value === data.value.baseUrl)
const dirty = computed(() => !!data.value && (mode.value !== data.value.mode || address.value !== data.value.baseUrl
  || model.value.trim() !== data.value.model || !!key.value))
const addressError = computed(() => {
  if (!address.value) return ''
  const invalid = '请填写 HTTPS 根地址（本机可用 HTTP），不要包含凭据、参数或片段。'
  try {
    const url = new URL(address.value)
    const local = ['localhost', '127.0.0.1', '[::1]'].includes(url.hostname)
    if (!/^(https|http):\/\//.test(address.value) || /[?#\\\s]/.test(address.value)
      || url.username || url.password || url.port === '0'
      || (url.protocol === 'http:' && !local)) return invalid
    if (address.value.endsWith('/chat/completions')) return '请去掉末尾的 /chat/completions，系统会自动追加。'
    return ''
  } catch {
    return invalid
  }
})
const ready = computed(() => !addressError.value && !!address.value && !!model.value.trim()
  && !!(reuse.value || key.value.trim()))
watch([baseUrl, model, key], () => {
  connection.value = 'untested'
  failure.value = result.value = ''
}, { flush: 'sync' })
watch(mode, () => { result.value = '' }, { flush: 'sync' })

function deepSeek() {
  const url = 'https://api.deepseek.com'
  if (dirty.value && (address.value || model.value || key.value)
    && !confirm('替换当前地址和模型名称？更换地址会清空尚未保存的密钥。')) return
  hideKey()
  mode.value = 'ONLINE'
  baseUrl.value = url
  model.value = 'deepseek-flash'
}

function handleFailure(e: unknown) {
  failure.value = message(e)
  if (e instanceof ApiError && e.status === 409) conflict.value = true
}

async function refresh() {
  if (busy.value || (dirty.value && !confirm('丢弃未保存的更改并读取最新配置？'))) return
  hideKey()
  busy.value = 'refresh'
  try {
    data.value = populate(await request<Settings>(path))
    failure.value = ''
    result.value = '已读取最新配置。'
  } catch (e) {
    handleFailure(e)
  } finally {
    busy.value = ''
  }
}

onBeforeRouteLeave(() => !busy.value && (!dirty.value || confirm('离开后将丢弃未保存的模型配置，确定离开？')))

async function toggleKey() {
  if (!data.value || busy.value) return
  if (visible.value) return hideKey()
  failure.value = ''
  if (reuse.value && !key.value) {
    busy.value = 'reveal'
    try {
      const result = await request<{ apiKey: string }>(path + '/reveal?revision=' + data.value.revision, 'POST')
      if (document.hidden) return
      storedKey.value = result.apiKey
    } catch (e) {
      handleFailure(e)
      return
    } finally {
      busy.value = ''
    }
  }
  visible.value = true
  timer = setTimeout(hideKey, 30000)
}

async function apply(action: 'test' | 'save' | 'clear') {
  if (!data.value || busy.value) return
  const clear = action === 'clear'
  const test = action === 'test'
  if (!clear && (!ready.value || (!test && mode.value === 'ONLINE' && connection.value === 'failed'))) return
  if (clear && !confirm('删除已保存的模型地址、名称和密钥，并切换到模拟模式？')) return
  if (action === 'save' && mode.value === 'ONLINE' &&
    !confirm((connection.value === 'passed' ? '' : '当前配置尚未通过连接测试。') + '启用后，全站新评测会将学生源码和参考答案等发送至 ' + address.value + '，可能产生费用。确认已获授权并保存？')) return
  hideKey()
  busy.value = action
  failure.value = result.value = ''
  const revision = data.value.revision
  const input = clear ? { revision, mode: 'MOCK' } :
    { revision, mode: mode.value, baseUrl: address.value, model: model.value.trim(), apiKey: key.value.trim() }
  try {
    if (test) {
      await request(path + '/test', 'POST', input)
      connection.value = 'passed'
      result.value = '连接成功，模型已返回 JSON。' + (!dirty.value ? '测试未更改生效配置。' :
        mode.value === 'ONLINE' ? '保存配置后才会启用。' : '当前选择模拟模式，保存后不会调用在线模型。')
    } else {
      data.value = populate(await request<Settings>(path, 'PUT', input))
      result.value = clear ? '配置已清除，当前使用模拟模式。' : '已保存，新评测将使用此配置。'
    }
  } catch (e) {
    if (test) connection.value = 'failed'
    handleFailure(e)
  } finally {
    busy.value = ''
  }
}
</script>

<template>
  <LoadState v-if="!data" :error="error" @retry="retry" />
  <div v-else class="stack">
    <div class="between">
      <FieldTitle item="radio" title="大模型接入"/>
      <span v-if="dirty" class="badge warn">有未保存的更改</span>
    </div>
    <div class="layout">
      <form class="panel" autocomplete="off" @submit.prevent="apply('save')">
        <fieldset class="pad stack" :disabled="!!busy">
          <div class="between">
            <h2 class="row"><Server />评测模型</h2>
            <button class="link" type="button" @click="deepSeek">填入 DeepSeek 配置</button>
          </div>
          <div class="fields">
            <label v-for="item in (['MOCK', 'ONLINE'] as const)" :key="item" class="choice" :class="{ selected: item === mode }">
              <input v-model="mode" type="radio" name="mode" :value="item">
              <span>{{ item === 'MOCK' ? '模拟模式' : '在线模型' }}
                <small>{{ item === 'MOCK' ? '回放预置反馈，无模型费用' : '调用兼容 OpenAI 的服务' }}</small>
              </span>
            </label>
          </div>
          <label>服务地址（Base URL）
            <input v-model="baseUrl" type="url" maxlength="512" placeholder="https://api.openai.com/v1"
              required :aria-invalid="!!addressError">
            <small v-if="addressError" role="alert">{{ addressError }}</small>
            <small v-else>填写服务根地址，系统会自动追加 /chat/completions。</small>
          </label>
          <label>模型名称
            <input v-model="model" maxlength="180" placeholder="例如 gpt-4o-mini" required>
          </label>
          <div class="key-field">
            <label for="model-key">API Key</label>
            <div class="field-icon"><KeyRound />
              <input v-if="storedKey" id="model-key" :value="storedKey" type="text" readonly autocomplete="off" spellcheck="false">
              <input v-else id="model-key" v-model="key" :type="visible ? 'text' : 'password'" autocomplete="new-password"
                maxlength="4096" spellcheck="false" :required="!reuse"
                :placeholder="reuse ? '••••••••••••••••' : '输入服务商提供的密钥'">
              <button type="button" class="icon" :aria-label="visible ? '隐藏密钥' : '查看密钥'"
                :title="visible ? '隐藏密钥' : '查看密钥'" :disabled="!reuse && !key" @click="toggleKey">
                <EyeOff v-if="visible" /><Eye v-else />
              </button>
            </div>
            <small v-if="visible">30 秒后自动隐藏。{{ storedKey ? '隐藏后可输入新密钥。' : '' }}</small>
            <small v-else-if="reuse">已加密保存。留空沿用原密钥，输入新密钥可替换。</small>
            <small v-else>{{ data.hasKey ? '服务地址已改变，请重新输入密钥。' : '密钥在服务端加密保存。' }}</small>
          </div>
          <p v-if="failure" class="alert" role="alert">{{ failure }}</p>
          <p v-if="result" class="success" role="status">{{ result }}</p>
          <small v-if="conflict">若配置已被修改，请读取最新配置；若有评测正在处理，请稍后重试保存。</small>
          <small v-else-if="connection === 'failed' && mode === 'ONLINE'">连接测试失败，请检查配置并重新测试后再启用。</small>
          <small v-else-if="dirty && mode === 'MOCK'">保存后仍使用模拟模式。若要启用在线服务，请选择「在线模型」。</small>
          <div class="between">
            <button type="button" :disabled="!ready" @click="apply('test')">
              <Cable />{{ busy === 'test' ? '连接中…' : '测试连接' }}
            </button>
            <button v-if="dirty || conflict" class="link" type="button" @click="refresh">读取最新配置</button>
            <button class="primary" :disabled="!dirty || !ready || (mode === 'ONLINE' && connection === 'failed')"><Save />{{ busy === 'save' ? '保存中…' : '保存配置' }}</button>
          </div>
        </fieldset>
      </form>
      <aside class="stack">
        <div class="current pad">
          <span class="row"><i/>当前生效 · {{ data.mode === 'ONLINE' ? '在线模型' : '模拟模式' }}</span>
          <h2>{{ data.mode === 'ONLINE' ? data.model : '本地模拟' }}</h2>
          <small>{{ data.mode === 'ONLINE' ? '新提交与复评使用此模型' : '仅支持预置源码的模拟反馈' }}</small>
        </div>
        <section class="panel pad stack">
        <h2 class="row"><LockKeyhole />使用说明</h2>
        <div><h3>全站共享</h3><p>教师保存后，新提交和复评立即生效。历史报告保持不变。切换到模拟模式可以保留已保存的密钥。</p></div>
        <div><h3>测试连接</h3><p>测试会发送一条简短请求，可能产生费用。不会发送学生代码，也不会自动启用模型。</p></div>
        <div><h3>数据与权限</h3><p>在线评测会发送题面、参考答案、源码和判题证据。隐藏用例仅发送摘要。请确认服务可信且已获授权。</p></div>
        <button v-if="data.hasKey" type="button" class="danger" :disabled="!!busy" @click="apply('clear')"><Trash2 />清除接入配置</button>
        </section>
      </aside>
    </div>
  </div>
</template>

<style scoped>
.current { position:relative; background:linear-gradient(90deg,#041a32f5,#06213d70),url(/scenes/ridge-night.webp) 48% 50% / cover; overflow:hidden; border-radius:20px; color:white }

.current span,.current small,.current h2 { position:relative }
.current span { font-size:13px; color:#acffe6 }
.current small { color:#e3f7ff }
.current h2 { font-size:22px; margin:12px 0 3px }
.current i { width:7px; height:7px; border-radius:50%; background:#74edc6; box-shadow:0 0 0 4px #66f9dc24 }
.key-field { display:grid; gap:7px }
.key-field input { padding-right:48px }
.key-field button { position:absolute; right:6px }
.layout { display:grid; gap:20px; grid-template-columns:minmax(0,2fr) minmax(270px,1fr); align-items:start }
small[role="alert"] { color:var(--red) }
fieldset { border:0; gap:17px; margin:0; min-inline-size:0 }
.choice { display:flex; transition:background .2s,border-color .2s; gap:12px; align-items:center; border:1px solid var(--line); padding:15px; border-radius:10px; cursor:pointer }
.choice:hover { border-color:var(--blue) }
.choice.selected { border-color:var(--blue); background:var(--tint); color:var(--blue) }
.choice input { width:16px; height:16px; flex:none; margin:0; accent-color:var(--blue) }
.choice small { display:block; margin-top:3px }
h2 svg { color:var(--blue) }
aside p { font-size:13px; margin-top:6px; color:var(--muted); line-height:1.85 }
@media(max-width:820px) { .layout { grid-template-columns:minmax(0,1fr) } }
</style>
