<script setup lang="ts">
defineProps<{ item:'clipboard' | 'monitor' | 'guide' | 'radio', title:string }>()
</script>

<template>
  <div class="field-title">
    <i aria-hidden="true" :class="item"/>
    <div>
      <h1>{{ title }}</h1>
      <slot/>
    </div>
  </div>
</template>

<style scoped>
.field-title { display:flex; align-items:center; gap:15px; min-width:0 }
i { display:block; flex:none; width:72px; aspect-ratio:1; background:url(/scenes/kit.webp) 0 0 / 200% 200%; animation:land .58s var(--ease) }
i.monitor { background-position:100% 0 }
i.guide { background-position:0 100% }
i.radio { background-position:100% 100% }
@keyframes land { from { opacity:0; transform:translateY(-12px) rotate(-13deg) } 65% { transform:translateY(2px) rotate(3deg) } }
@media(max-width:700px) {
  .field-title { gap:9px }
  i { width:56px }
}
</style>
