<script setup lang="ts">
import { GripVertical } from '@lucide/vue'

const ratio = defineModel<number>({ required:true })
function move(value:number) {
  ratio.value = Math.min(60, Math.max(30, Math.round(value)))
}
function drag(event:PointerEvent) {
  const bar = event.currentTarget as HTMLElement
  if (!bar.hasPointerCapture(event.pointerId)) return
  const { left, width } = bar.parentElement!.getBoundingClientRect()
  move(100 * (event.clientX - left) / width)
}
</script>

<template>
  <div class="grip" tabindex="0" role="separator" aria-label="题面宽度" aria-orientation="vertical"
    :aria-valuenow="ratio" :aria-valuetext="ratio+'%'" :aria-valuemin="30" :aria-valuemax="60"
    title="拖动或使用左右键调整宽度，双击复位"
    @pointerdown.prevent="($event.currentTarget as HTMLElement).setPointerCapture($event.pointerId)"
    @pointermove="drag" @dblclick="move(40)"
    @keydown.left.prevent="move(ratio-2)" @keydown.right.prevent="move(ratio+2)"
    @keydown.home.prevent="move(30)" @keydown.end.prevent="move(60)">
    <GripVertical :size="16"/>
  </div>
</template>

<style scoped>
.grip { display:grid; place-items:center; align-self:stretch; border-radius:10px; touch-action:none; cursor:col-resize; color:var(--muted); transition:background .2s }
.grip:hover,.grip:active { background:var(--tint); color:var(--blue) }
@media(max-width:900px) { .grip { display:none } }
</style>
