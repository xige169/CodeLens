<script setup lang="ts">
import { computed } from 'vue'
import { Pause, Play } from '@lucide/vue'
import { scenePaused } from '../scene'

const label = computed(() => scenePaused.value ? '播放场景动效' : '暂停场景动效')
</script>
<template>
  <button class="icon motion" type="button" :aria-label="label" :title="label" @click="scenePaused = !scenePaused">
    <component :is="scenePaused ? Play : Pause"/>
  </button>
</template>
<style scoped>
.motion svg { width:16px; fill:currentColor; stroke-width:1.5 }
@media(prefers-reduced-motion:reduce) { .motion { display:none } }
</style>
