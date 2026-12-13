<script setup lang="ts">
import { computed, ref } from 'vue'
import { FileUp } from '@lucide/vue'
import { parseCases } from '../caseImport'
import type { CaseInput } from '../types'

const props = defineProps<{ available: number }>()
const emit = defineEmits<{ append: [rows: CaseInput[]] }>()
const rows = ref<CaseInput[]>([])
const filename = ref('')
const failure = ref('')
const reading = ref(false)
const reviewed = ref(false)
const boundary = computed(() => rows.value.filter(row => row.kind === 'BOUNDARY').length)
const publicRows = computed(() => rows.value.flatMap((row, index) => row.visible ? [index + 1] : []))
const template = 'data:application/json;charset=utf-8,' + encodeURIComponent(JSON.stringify([
  { kind: 'NORMAL', visible: false, inputData: '2 3\n', expectedOutput: '5\n', feature: '正整数' },
  { kind: 'BOUNDARY', visible: false, inputData: '0 0\n', expectedOutput: '0\n', feature: '零值' },
], null, 2))

function reset() {
  filename.value = failure.value = ''
  rows.value = []
  reviewed.value = false
}

async function choose(event: Event) {
  const input = event.target as HTMLInputElement
  const file = input.files?.[0]
  if (!file) return
  input.value = ''
  reset()
  filename.value = file.name
  reading.value = true
  try {
    if (file.size > 16 * 1024 * 1024) throw new Error('文件超过 16 MB，请拆分后导入。')
    const text = new TextDecoder('utf-8', { fatal: true }).decode(await file.arrayBuffer())
    rows.value = parseCases(text, props.available)
  } catch (error) {
    failure.value = error instanceof TypeError ? '请使用 UTF-8 编码。' : (error as Error).message
  } finally {
    reading.value = false
  }
}

function append() {
  emit('append', rows.value)
  reset()
}
</script>

<template>
  <details class="import">
    <summary><FileUp :size="17"/> 批量导入 JSON</summary>
    <div class="body">
      <div class="between">
        <span>仅本地预览，追加不覆盖已有用例。省略 visible 默认隐藏，摘要始终对学生可见。</span>
        <a :href="template" download="codelens-cases.json">下载示例模板</a>
      </div>
      <div class="row">
        <label class="button picker">
          <input type="file" accept=".json,application/json" :disabled="reading" @change="choose">
          选择 UTF-8 JSON 文件
        </label>
        <span class="muted">{{ reading ? '正在读取…' : filename || '最多 16 MB' }}</span>
      </div>
      <p v-if="failure" role="alert" class="alert">{{ failure }}</p>
      <template v-if="rows.length">
        <div class="row" aria-live="polite">
          <strong>待追加 {{ rows.length }} 条</strong>
          <span class="badge">普通 {{ rows.length - boundary }}</span>
          <span class="badge">边界 {{ boundary }}</span>
          <span class="badge" :class="{warn:publicRows.length}">公开 {{ publicRows.length }}</span>
          <span class="badge">隐藏 {{ rows.length - publicRows.length }}</span>
        </div>
        <p v-if="rows.length > available" class="alert" role="alert">剩余 {{ available }} 个位置，请减少用例后再追加。</p>
        <details class="preview">
          <summary>逐条核对输入、输出和摘要</summary>
          <div v-for="(row, index) in rows" :key="index">
            <strong>#{{ index+1 }} · {{ row.visible ? '公开' : '隐藏' }} · {{ row.feature || '无摘要' }}</strong>
            <div class="fields">
              <div>输入<pre>{{ row.inputData }}</pre></div>
              <div>预期<pre>{{ row.expectedOutput }}</pre></div>
            </div>
          </div>
        </details>
        <label v-if="publicRows.length" class="row">
          <input v-model="reviewed" type="checkbox">
          确认向学生公开第 {{ publicRows.join('、') }} 条的输入与预期输出
        </label>
        <div class="row">
          <button type="button" class="primary" :disabled="rows.length > available || (!!publicRows.length && !reviewed)" @click="append">追加到草稿</button>
          <button type="button" @click="reset">取消导入</button>
        </div>
      </template>
    </div>
  </details>
</template>

<style scoped>
.import { border:1px solid var(--line); border-radius:12px; overflow-wrap:anywhere }
summary { padding:14px 18px; cursor:pointer; font-weight:600; color:var(--blue) }
summary svg { vertical-align:middle }
.body { padding:0 18px 18px; display:grid; grid-template-columns:minmax(0,1fr); gap:12px }
.body > * { min-width:0 }
.picker { position:relative; overflow:hidden }
.picker:focus-within { outline:3px solid #24bca6 }
.picker input { position:absolute; inset:0; height:100%; opacity:0; cursor:pointer }
.preview { max-height:320px; overflow:auto; background:var(--paper); border-radius:10px }
.preview > div { padding:12px 18px; border-top:1px solid var(--line) }
pre { background:var(--surface) }
</style>
