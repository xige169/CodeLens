<script setup lang="ts">
import type { Modes } from '../types'
defineProps<{ modes: Modes }>()
</script>

<template>
  <span class="modes">
    <span class="badge" :class="modes.judgeMode === 'DOCKER' ? 'good' : 'warn'">
      {{ modes.judgeMode === 'DOCKER' ? 'Docker 判题' : '模拟判题' }}
    </span>
    <span class="badge" :class="modes.llmMode === 'ONLINE' ? 'blue' : 'warn'">
      {{ modes.llmMode === 'ONLINE' ? '在线模型' : '模拟模型' }}
    </span>
  </span>
</template>

<style scoped>
.modes { display:inline-flex; gap:5px; align-items:start; flex-wrap:wrap }
</style>
