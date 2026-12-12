<script setup lang="ts">
import { RefreshCw } from '@lucide/vue'
defineProps<{ error: string, label?: string }>()
defineEmits<{ retry: [] }>()
</script>

<template>
  <div v-if="error" class="empty" role="alert">
    <p>{{ error }}</p>
    <button @click="$emit('retry')"><RefreshCw />重新加载</button>
  </div>
  <div v-else class="empty" role="status">{{ label || '正在加载…' }}</div>
</template>

<style scoped>
button { margin-top:18px }
</style>
