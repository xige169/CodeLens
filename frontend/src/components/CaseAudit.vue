<script setup lang="ts">
import { computed } from 'vue'
import type { CaseInput } from '../types'

const props = defineProps<{ rows: CaseInput[] }>()
defineEmits<{ locate: [index: number] }>()
const normal = computed(() => props.rows.filter(row => row.kind === 'NORMAL').length)
const published = computed(() => props.rows.filter(row => row.visible).length)
const groups = computed(() => {
  const inputs = new Map<string, number[]>()
  props.rows.forEach((row, index) => {
    const indexes = inputs.get(row.inputData)
    if (indexes) indexes.push(index)
    else inputs.set(row.inputData, [index])
  })
  return [...inputs.values()].filter(indices => indices.length > 1).map(indices => {
    const rows = indices.map(i => props.rows[i]!)
    return {
      indices,
      different: new Set(rows.map(row => row.expectedOutput)).size > 1,
      exposed: new Set(rows.map(row => row.visible)).size > 1,
    }
  }).sort((a, b) => Number(b.different) - Number(a.different))
})
</script>

<template>
  <section class="audit" aria-label="整组检查">
    <div class="row">
      <strong>整组检查</strong>
      <span>普通 {{ normal }} · 边界 {{ rows.length - normal }}</span>
      <span>公开 {{ published }} · 隐藏 {{ rows.length - published }}</span>
    </div>
    <template v-if="groups.length">
      <p>有 {{ groups.length }} 组输入完全相同。按原文比较，包含空格和换行。点击编号可清除筛选并定位，不会改写用例。</p>
      <ul>
        <li v-for="group in groups" :key="group.indices[0]" class="row">
          <b v-if="group.different">输出原文不同</b>
          <span v-else>重复用例，注意评分权重</span>
          <span v-if="group.exposed">隐藏输入也出现在公开样例中</span>
          <button v-for="index in group.indices" :key="index" type="button"
            :aria-label="'定位第 ' + (index + 1) + ' 条用例'" @click="$emit('locate', index)">#{{ index + 1 }}</button>
        </li>
      </ul>
    </template>
  </section>
</template>

<style scoped>
.audit { border:1px solid var(--line); border-radius:12px; padding:14px 18px; font-size:14px }
.audit > div span, p { color:var(--subink) }
p { margin-top:8px }
ul { margin:8px 0 0; padding:0; max-height:220px; overflow:auto }
li { background:color-mix(in srgb,#ffad38 14%,var(--surface)); border-radius:8px; padding:8px 12px; color:var(--amber) }
li + li { margin-top:6px }
li span { color:inherit }
li button { min-height:32px; padding:4px 10px; color:var(--blue) }
</style>
