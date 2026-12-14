<script setup lang="ts">
import { nextTick, ref } from 'vue'
import { BookOpen, X } from '@lucide/vue'
import type { CaseInput, ProblemInput } from '../types'
import ProblemStatement from './ProblemStatement.vue'

defineProps<{
  statement: ProblemInput
  samples: Pick<CaseInput, 'kind' | 'inputData' | 'expectedOutput'>[]
  unsaved: boolean
  disabled: boolean
}>()

const dialog = ref<HTMLDialogElement>()
const opened = ref(false)

async function preview() {
  opened.value = true
  await nextTick()
  dialog.value?.showModal()
}
</script>

<template>
  <button type="button" aria-haspopup="dialog" :disabled="disabled" @click="preview">
    <BookOpen/>学生视角预览
  </button>
  <Teleport to="body">
    <dialog ref="dialog" aria-label="学生视角预览" @close="opened=false">
      <template v-if="opened">
        <header class="between">
          <div class="row">
            <BookOpen :size="18"/><strong>学生视角预览</strong>
            <span v-if="unsaved" class="badge warn">含未保存修改</span>
          </div>
          <button type="button" class="icon" aria-label="关闭预览" autofocus @click="dialog?.close()"><X/></button>
        </header>
        <section tabindex="0" aria-label="题面" class="stack pad">
          <ProblemStatement :problem="statement" :samples="samples"/>
        </section>
        <footer class="between">
          <span class="muted">仅预览当前题面和 {{ samples.length }} 条公开样例，不会保存或发布。</span>
          <button class="primary" type="button" @click="dialog?.close()">返回编辑</button>
        </footer>
      </template>
    </dialog>
  </Teleport>
</template>

<style scoped>
dialog { width:min(720px,95vw); max-width:none; max-height:92svh; padding:0; border-radius:18px; border:1px solid var(--line); color:var(--ink); background:var(--surface); box-shadow:0 26px 80px #081e3233 }
dialog[open] { display:flex; flex-direction:column }
dialog::backdrop { background:#09233185; backdrop-filter:blur(6px) }
header,footer { flex:none; padding:14px 24px }
header { color:var(--blue); border-bottom:1px solid var(--line); flex-wrap:nowrap }
header .row { gap:7px }
section { overflow:auto; overscroll-behavior:contain; background:linear-gradient(140deg,var(--card-wash),var(--surface) 36%); outline-offset:-3px }
footer { border-top:1px solid var(--line) }
footer span { flex:1; min-width:120px }
@media(max-width:620px) {
  header,footer { padding:10px 14px; gap:6px }
  section { padding:16px }
  footer span { font-size:12px }
}
</style>
