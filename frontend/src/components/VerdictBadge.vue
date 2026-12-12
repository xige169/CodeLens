<script setup lang="ts">
import { verdicts } from '../format'
defineProps<{ verdict?: string | null }>()
</script>

<template>
  <span v-if="verdict" class="badge" :class="{
    good: verdict === 'AC', warn: verdict === 'SYSTEM_ERROR',
    bad: !['AC','SYSTEM_ERROR','NOT_RUN'].includes(verdict),
  }">{{ verdict }} · {{ verdicts[verdict] }}</span>
  <span v-else class="muted">—</span>
</template>
