<script setup lang="ts">
import SceneToggle from './SceneToggle.vue'
import Breeze from './Breeze.vue'
defineProps<{ title:string }>()
</script>

<template>
  <section class="ridge">
    <Breeze/>
    <div class="intro">
      <div class="row">
        <h1>{{ title }}</h1><span>C++17</span>
      </div>
      <slot/>
    </div>
    <SceneToggle/>
  </section>
</template>

<style scoped>
.ridge { --mist:#e6faf6; min-height:clamp(228px,20vw,260px); display:flex; align-items:center; border-radius:24px; background:linear-gradient(90deg,var(--mist),transparent 52%),var(--ridge) 50% 52% / cover; position:relative; overflow:hidden; box-shadow:var(--shadow),inset 0 0 0 1px #0d3c4110 }
:global(.dark .ridge) { --mist:#0e293e }
.intro { width:min(396px,50%); padding-left:clamp(28px,3vw,44px); display:grid; gap:19px; position:relative; animation:enter .55s var(--ease) }
h1 { font-size:clamp(30px,2.6vw,39px); line-height:1.24; letter-spacing:.03em }
span { font:750 13px var(--mono); border-radius:7px; padding:4px 8px; color:var(--blue); background:color-mix(in srgb,var(--surface) 70%,transparent); margin-left:4px }
.icon { position:absolute; right:15px; bottom:15px; background:color-mix(in srgb,var(--surface) 80%,transparent); color:var(--ink); width:31px; height:31px }

@media(max-width:950px) {
  .ridge { background-position:0,70% center; background-image:linear-gradient(90deg,var(--mist) 10%,transparent 72%),var(--ridge) }
}
@media(max-width:700px) {
  .ridge { min-height:198px; border-radius:18px; background-position:0,79% center; background-image:linear-gradient(90deg,var(--mist) 9%,transparent 76%),var(--ridge) }
  .intro { width:100%; padding:20px; gap:14px }
  .icon { right:10px; top:10px }
}
@media(max-width:500px) {
  .ridge { background-image:linear-gradient(0deg,var(--mist) 2%,transparent 42%),linear-gradient(90deg,var(--mist) 15%,transparent 74%),var(--ridge); background-position:0,0,80% 100%; background-size:cover,cover,cover; background-color:var(--mist); background-repeat:no-repeat }
  .intro { padding:16px }
  h1 { font-size:25px }
  span { font-size:11px; margin:0; padding:3px 6px }
}
</style>
