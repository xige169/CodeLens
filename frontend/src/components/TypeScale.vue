<script setup lang="ts">
import { Minus, Plus } from '@lucide/vue'
const size = defineModel<number>({ required:true })
</script>
<template>
  <div class="scale" role="group" aria-label="代码字号">
    <button type="button" class="icon" :disabled="size<=12" title="缩小字号" aria-label="缩小字号" @click="size--"><Minus/></button>
    <button type="button" class="icon" title="恢复默认字号" aria-label="恢复默认字号" @click="size=15">{{ size }}</button>
    <button type="button" class="icon" :disabled="size>=22" title="放大字号" aria-label="放大字号" @click="size++"><Plus/></button>
  </div>
</template>
<style scoped>
.scale { display:inline-flex; align-items:center; gap:0; border:1px solid color-mix(in srgb,currentColor 22%,transparent); border-radius:24px; padding:2px }
.scale button { color:inherit; height:27px; width:27px; font:600 12px var(--mono) }
.scale button:hover:not(:disabled) { color:inherit; background:color-mix(in srgb,currentColor 12%,transparent) }
.scale svg { width:14px }
</style>
