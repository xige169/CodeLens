<script setup lang="ts">
import { CircleCheck, CircleX, Clock, TriangleAlert, Minus } from '@lucide/vue'
import { verdicts } from '../format'
defineProps<{ verdict?: string | null }>()
</script>
<template>
  <span v-if="verdict" class="badge" :title="verdict" :class="{
    good: verdict === 'AC', warn: ['SYSTEM_ERROR','TLE','CE'].includes(verdict),
    bad: ['WA','RE','MLE','OLE'].includes(verdict),
  }"><component :is="verdict === 'AC' ? CircleCheck : verdict === 'NOT_RUN' ? Minus : verdict === 'TLE' ? Clock : ['CE','SYSTEM_ERROR'].includes(verdict) ? TriangleAlert : CircleX" :size="14"/>{{ verdicts[verdict] ?? verdict }}</span>
  <span v-else class="muted">—</span>
</template>
