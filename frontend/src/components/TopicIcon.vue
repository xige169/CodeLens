<script setup lang="ts">
import { computed } from 'vue'
import { Sigma, ChartNoAxesColumnIncreasing, Binary, Braces, CalendarDays, SquareTerminal } from '@lucide/vue'
const props = defineProps<{ title: string }>()
const themes = [
  [/求和/,Sigma,'mint'], [/最大|最小/,ChartNoAxesColumnIncreasing,'blueberry'], [/偶数|奇数/,Binary,'apricot'],
  [/绝对值/,Braces,'lilac'], [/闰年|日期/,CalendarDays,'sky'],
] as const
const icon = computed(() => themes.find(([pattern]) => pattern.test(props.title)) ?? [null,SquareTerminal,'mint'] as const)
</script>
<template>
  <span class="topic" :class="icon[2]"><component :is="icon[1]" :size="22" /></span>
</template>
<style scoped>
.topic { display:grid; place-items:center; width:46px; height:46px; flex:none; background:#e0f8ef; color:#008871; border-radius:14px }
.blueberry { background:#e9efff; color:#4364bd }
.apricot { background:#fff1dc; color:#b66c10 }
.lilac { background:#f2ecff; color:#7555c5 }
.sky { background:#e1f5fd; color:#197e9e }
</style>
