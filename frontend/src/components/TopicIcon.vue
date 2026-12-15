<script setup lang="ts">
import { computed } from 'vue'
const props = defineProps<{ title:string }>()
const scene = computed(() => {
  const known = [/求和/,/最大|最小/,/偶数|奇数/,/绝对值/,/闰年|日期/].findIndex(re => re.test(props.title))
  return known < 0 ? props.title.charCodeAt(0) % 5 : known
})
</script>

<template>
  <svg viewBox="0 0 60 60" class="topic" :class="'scene-'+scene" aria-hidden="true">
    <rect width="60" height="60" fill="var(--sky)"/>
    <circle :cx="scene%2 ? 19 : 41" cy="18" r="9" fill="var(--sun)"/>
    <path fill="#fff" opacity=".8" d="M-2 19h22q0-4-5-4-2-6-7-2-6-1-10 6M44 25h20v-6q-4-2-8 2-7-1-12 4"/>
    <g v-if="scene===0 || scene===3">
      <path fill="var(--far)" d="M-2 46 19 21 33 33 42 26 63 45V60H0Z"/>
      <path fill="#fff" d="m11 31 8-10 10 9-8-3-3 3-1-3Z"/>
    </g>
    <path v-else fill="var(--far)" d="M0 33q16 7 31-1t29-4v33H0Z"/>
    <path fill="var(--near)" d="M0 51Q7 42 27 41T60 31V61H0Z"/>
    <path v-if="scene===1 || scene===4" d="M40 40V19m0 0-10 8m10-8-2-13m2 13 12 4" stroke="white" stroke-width="2.4" stroke-linecap="round"/>
    <path fill="var(--pine)" d="M0 37Q12 44 26 46T60 56V60H0Z"/>
    <path v-if="scene!==4" fill="var(--pine)" d="m8 44 5-10h-3l5-11 5 11h-3l5 10Zm12 4 6-14 6 14Z"/>
    <path v-if="scene===2" fill="var(--sun)" d="M0 49q31 1 60-6v7Q39 49 0 55Z"/>
  </svg>
</template>

<style scoped>
.topic { --sky:#c0f1ee; --sun:#ffb13f; --far:#74bec0; --near:#6eb785; --pine:#1f7863; width:48px; height:48px; flex:none; border-radius:50%; overflow:hidden }
.scene-1 { --sky:#c8e6fe; --far:#8cc4db; --near:#409eb6; --pine:#286685 }
.scene-2 { --sky:#ffe6b8; --sun:#ff9833; --far:#ffbc61; --near:#ee8743; --pine:#a14f38 }
.scene-3 { --sky:#cdcfee; --sun:#fff9d6; --far:#9194c9; --near:#676ea3; --pine:#45497d }
.scene-4 { --sky:#bce9f6; --far:#aecd64; --near:#7aae56; --pine:#498467 }
</style>
