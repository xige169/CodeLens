<script setup lang="ts">
import SceneToggle from './SceneToggle.vue'

defineProps<{ title:string }>()
</script>
<template>
  <section class="trailhead">
    <div class="row">
      <h1>{{ title }}</h1>
      <span>C++17</span>
    </div>
    <slot/>
    <SceneToggle/>
  </section>
</template>
<style scoped>
.trailhead { position:relative; display:flex; align-items:flex-start; justify-content:center; flex-direction:column; gap:12px; min-height:calc(var(--vista) - var(--mast) - 36px); padding:10px 2% 16px }
.motion { position:absolute; bottom:19%; right:0; width:34px; height:34px; color:var(--ink); background:color-mix(in srgb,var(--surface) 85%,transparent) }
.row { gap:16px }
h1 { font-weight:850; font-size:clamp(36px,3.1vw,56px); line-height:1.2; letter-spacing:.03em }
span { font:750 14px var(--mono); padding:4px 9px; color:var(--blue); border:1px solid currentColor; border-radius:8px; transform:rotate(-5deg) }
@media(max-width:700px) {
  .trailhead { padding:12px 1% 25px; gap:14px }
  h1 { font-size:28px }
  span { font-size:11px; padding:3px 5px }
  .row { gap:8px }
}
</style>
