<script setup lang="ts">
import { computed, nextTick, onMounted, onBeforeUnmount, ref, watch } from 'vue'
import { ArrowUpRight, Search, SquareCode, X } from '@lucide/vue'
import { useRouter } from 'vue-router'
import { message, query, request, teacher } from '../api'
import type { Page, Problem } from '../types'

const props = defineProps<{ links: { title:string, admin?:string, path:string }[] }>()
const dialog = ref<HTMLDialogElement>()
const input = ref<HTMLInputElement>()
const opened = ref(false)
const search = ref('')
const matches = ref<Problem[]>([])
const active = ref(0)
const loading = ref(false)
const error = ref('')
const router = useRouter()
const shortcut = navigator.platform.includes('Mac') ? '⌘ K' : 'Ctrl K'
const items = computed(() => {
  const pages = props.links.map(link => ({
    title:teacher.value && link.admin ? link.admin : link.title, path:link.path, type:'页面',
  })).filter(link => link.title.includes(search.value.trim()))
  return [...pages, ...matches.value.map(p => ({
    title:p.title, type:teacher.value ? '编辑题目' : '练习', path:'/problems/'+p.id+(teacher.value ? '/edit' : ''),
  }))]
})
watch([opened,search], ([open,term], _, cleanup) => {
  active.value=0
  matches.value=[]
  error.value=''
  if (!open) return
  loading.value=true
  const controller=new AbortController()
  const timer=setTimeout(async () => {
    try {
      const data=await request<Page<Problem>>('/problems'+query({title:term.trim(),pageSize:8}),'GET',undefined,controller.signal)
      if (!controller.signal.aborted) matches.value=data.items
    } catch(e) {
      if (!controller.signal.aborted) error.value=message(e)
    } finally { if (!controller.signal.aborted) loading.value=false }
  },140)
  cleanup(() => { clearTimeout(timer); controller.abort() })
})

async function show() {
  if (document.querySelector('dialog[open]')) return
  search.value=''
  opened.value=true
  await nextTick()
  dialog.value?.showModal()
  input.value?.focus()
}
function move(delta:number) {
  if (!items.value.length) return
  active.value=(active.value + delta + items.value.length) % items.value.length
  nextTick(() => document.getElementById('jump-'+active.value)?.scrollIntoView({ block:'nearest' }))
}
function go(index:number) {
  const item=items.value[index]
  if (!item) return
  dialog.value?.close()
  router.push(item.path)
}
function keyboard(e:KeyboardEvent) {
  if (!(e.ctrlKey || e.metaKey) || e.key.toLowerCase() !== 'k' || e.isComposing) return
  e.preventDefault()
  if (opened.value) dialog.value?.close()
  else show()
}
onMounted(()=>window.addEventListener('keydown',keyboard))
onBeforeUnmount(()=>window.removeEventListener('keydown',keyboard))
</script>

<template>
  <button class="jump" aria-label="快速跳转" aria-haspopup="dialog" @click="show">
    <Search/><span>快速跳转</span><kbd>{{ shortcut }}</kbd>
  </button>
  <Teleport to="body">
    <dialog ref="dialog" aria-label="快速跳转" @close="opened=false" @click.self="dialog?.close()">
      <div v-if="opened">
        <div class="entry"><Search :size="20"/>
          <input ref="input" v-model="search" role="combobox" aria-controls="jump-results" aria-expanded="true"
            :aria-activedescendant="items.length ? 'jump-'+active : undefined" aria-label="查找页面或题目"
            placeholder="查找页面或题目…" maxlength="200" autocomplete="off"
            @keydown.down.prevent="move(1)" @keydown.up.prevent="move(-1)" @keydown.enter.prevent="!$event.isComposing && go(active)">
          <button class="icon" aria-label="关闭" @click="dialog?.close()"><X/></button>
        </div>
        <div id="jump-results" role="listbox">
          <button v-for="(item,i) in items" :id="'jump-'+i" :key="item.path" role="option" tabindex="-1"
            :aria-selected="active===i" @mousemove="active=i" @click="go(i)">
            <ArrowUpRight v-if="item.type==='页面'"/><SquareCode v-else/>
            <span>{{ item.title }}</span><small>{{ item.type }}</small>
          </button>
          <p v-if="error" class="alert">{{ error }}</p>
          <p v-else-if="!items.length" class="empty">{{ loading ? '正在查找…' : '没有匹配的页面或题目' }}</p>
        </div>
        <footer class="muted">↑ ↓ 选择　 Enter 打开　 Esc 关闭</footer>
      </div>
    </dialog>
  </Teleport>
</template>

<style scoped>
.jump,.jump:hover:not(:disabled) { display:flex; justify-content:flex-start; background:#ffffff0b; border:1px solid #bcded921; color:#b9d2d8; padding:8px 12px; font-size:13px; gap:8px }
.jump:hover:not(:disabled) { background:#ffffff1a; color:white }
.jump svg { width:16px }
kbd { margin-left:auto; font:11px var(--mono); background:#ffffff0d; padding:2px 5px; border-radius:5px }
dialog { position:fixed; top:12svh; margin:0 auto; width:min(550px,92vw); max-height:78svh; border:1px solid var(--line); background:var(--surface); color:var(--ink); border-radius:20px; padding:0; box-shadow:0 32px 110px #021c3040 }
dialog[open] { animation:enter .22s ease-out }
dialog::backdrop { background:#0a233368; backdrop-filter:blur(5px) }
.entry { display:flex; gap:10px; align-items:center; padding:13px 20px; border-bottom:1px solid var(--line); color:var(--muted) }
.entry input { flex:1; color:var(--ink); border:0; box-shadow:none; background:none; padding-inline:0; font-size:16px }
#jump-results { max-height:50svh; overflow:auto; padding:9px }
[role=option] { color:var(--ink); width:100%; text-align:left; border:0; background:none; padding:12px 15px; justify-content:start; gap:12px }
[role=option] span { flex:1; overflow:hidden; text-overflow:ellipsis; white-space:nowrap }
[role=option][aria-selected=true] { background:var(--tint); color:var(--blue) }
footer { padding:12px 21px; border-top:1px solid var(--line); font-size:12px }
@media(max-width:1180px) { kbd { font-size:10px } }
@media(max-width:960px) {
  .jump span,kbd { display:none }
  .jump,.jump:hover:not(:disabled) { min-height:33px; padding:7px; margin-left:auto; border:none; justify-content:center }
}
</style>
