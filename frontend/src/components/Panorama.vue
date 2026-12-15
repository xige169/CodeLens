<script setup lang="ts">
import Breeze from './Breeze.vue'
import { scenePaused } from '../scene'
</script>

<template>
  <div class="panorama" :class="{paused:scenePaused}">
    <div class="painting"></div>
    <Breeze/>
  </div>
</template>

<style scoped>
.panorama { position:absolute; inset:0 0 auto; height:var(--vista); overflow:hidden; background:var(--sky); mask-image:linear-gradient(black 78%,transparent); pointer-events:none }
.painting { position:absolute; inset:0; background:var(--painting) 57% 53% / cover; transform-origin:74% 55%; animation:approach 1.2s var(--ease) backwards }
.paused .painting { animation-play-state:paused }
@keyframes approach { from { transform:scale(1.055) } }
@media(max-width:960px) {
  .painting { background-position:65% 50% }
}
@media(max-width:700px) {
  .painting { top:65px; background-position:69% 50%; mask-image:linear-gradient(transparent,#000 28%) }
  .painting::after { content:''; position:absolute; inset:0; background:linear-gradient(90deg,var(--sky),transparent 62%) }
}
</style>
