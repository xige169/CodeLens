<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { ChevronLeft, ChevronRight } from '@lucide/vue'
const props = defineProps<{ page: number, pageSize: number, total: number }>()
const pages = computed(() => Math.max(1, Math.ceil(props.total / props.pageSize)))
const target = ref(props.page)
watch(() => props.page, value => target.value=value)
const emit = defineEmits<{ change: [page: number] }>()
function jump() {
  if (Number.isInteger(target.value) && target.value >= 1 && target.value <= pages.value) emit('change',target.value)
}
</script>

<template>
  <div class="between muted">
    <span>共 {{ total }} 条记录</span>
    <form class="row" @submit.prevent="jump">
      <button type="button" class="icon" aria-label="上一页" :disabled="page <= 1" @click="emit('change', page - 1)"><ChevronLeft /></button>
      <input v-model.number="target" type="number" required min="1" :max="pages" aria-label="跳转页码" title="输入页码后按回车跳转" @keydown.esc="target=page"> / {{ pages }}
      <button type="button" class="icon" aria-label="下一页" :disabled="page >= pages" @click="emit('change', page + 1)"><ChevronRight /></button>
    </form>
  </div>
</template>

<style scoped>
.between { padding:12px 16px; gap:6px }
button { border:1px solid var(--line) }
.row input { width:60px; padding:5px 3px; text-align:center; font:13px var(--mono) }
@media(max-width:420px) { .between { padding:12px 4px } .row { gap:5px } }
</style>
