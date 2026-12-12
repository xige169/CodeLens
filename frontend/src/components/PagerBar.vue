<script setup lang="ts">
import { computed } from 'vue'
import { ChevronLeft, ChevronRight } from '@lucide/vue'
const props = defineProps<{ page: number, pageSize: number, total: number }>()
const pages = computed(() => Math.max(1, Math.ceil(props.total / props.pageSize)))
defineEmits<{ change: [page: number] }>()
</script>

<template>
  <div class="between muted">
    <span>共 {{ total }} 条记录</span>
    <div class="row">
      <button class="icon" aria-label="上一页" :disabled="page <= 1" @click="$emit('change', page - 1)"><ChevronLeft /></button>
      {{ page }} / {{ pages }}
      <button class="icon" aria-label="下一页" :disabled="page >= pages" @click="$emit('change', page + 1)"><ChevronRight /></button>
    </div>
  </div>
</template>

<style scoped>
.between { padding:12px 18px 12px 24px }
button { border:1px solid var(--line) }
</style>
