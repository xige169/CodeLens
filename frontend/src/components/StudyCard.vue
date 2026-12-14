<script setup lang="ts">
import { computed, nextTick, ref } from 'vue'
import { BookOpen, Download, X } from '@lucide/vue'
import { user } from '../api'
import { studyCard } from '../studyCard'
import type { Dictionary, Dimension, Report, Submission } from '../types'

const props = defineProps<{ report: Report, submission: Submission, rows: Dimension[], dictionary: Dictionary | null }>()
const visible = computed(() => user.value?.role === 'STUDENT' && user.value.id === props.submission.studentId &&
  props.report.submissionId === props.submission.id)
const dialog = ref<HTMLDialogElement>()
const text = computed(() => studyCard(props.report, props.rows, props.dictionary,
  props.submission.problem.title, props.submission.problem.revision))
const failed = ref(false)
const previewing = ref(false)
async function preview() {
  failed.value = false
  previewing.value = true
  await nextTick()
  dialog.value?.showModal()
}
function download() {
  if (!visible.value) return
  try {
    const link = document.createElement('a')
    const url = URL.createObjectURL(new Blob(['\uFEFF', text.value], { type: 'text/plain;charset=utf-8' }))
    link.href = url
    link.download = 'codelens-study-' + props.report.evaluationId + '.txt'
    setTimeout(() => URL.revokeObjectURL(url), 2000)
    link.click()
    dialog.value?.close()
  } catch { failed.value = true }
}
</script>

<template>
  <template v-if="visible">
    <button @click="preview"><BookOpen />复习卡</button>
    <dialog v-if="previewing" ref="dialog" @close="previewing = false" aria-labelledby="study-title">
      <header class="between">
        <h2 id="study-title" class="row"><BookOpen />复习卡预览</h2>
        <button class="icon" aria-label="关闭复习卡" @click="dialog?.close()"><X /></button>
      </header>
      <pre tabindex="0">{{ text }}</pre>
      <footer>
        <p class="muted">仅下载以上内容，不含源码、用例和模型原文。</p>
        <p v-if="failed" role="alert">下载失败，请复制上方文本。</p>
        <button class="primary" @click="download"><Download />下载 TXT</button>
      </footer>
    </dialog>
  </template>
</template>

<style scoped>
dialog { width:min(560px,94vw); max-height:90svh; padding:0; border:1px solid var(--line); border-radius:18px; background:var(--surface); color:var(--ink); overflow:hidden }
dialog[open] { display:flex; flex-direction:column }
dialog::backdrop { background:#0b243a70 }
h2 { color:var(--blue) }
header,footer { padding:12px 20px }
pre { font:inherit; white-space:pre-wrap; overflow:auto; overflow-wrap:anywhere; background:var(--card-wash); padding:18px 20px; line-height:1.72 }
footer { display:flex; flex-wrap:wrap; gap:10px; justify-content:space-between; align-items:center }
footer p { font-size:13px }
</style>
