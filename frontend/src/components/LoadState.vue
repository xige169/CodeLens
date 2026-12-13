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
  <div v-else class="skeleton" role="status" :aria-label="label || '正在加载'">
    <div v-for="i in 3" :key="i"><i/><span/><span/></div>
  </div>
</template>
<style scoped>
button { margin-top:18px }
.skeleton { padding:22px; background:white; border-radius:18px }
.skeleton div { display:grid; gap:12px; padding:18px 0; grid-template-columns:44px auto }
.skeleton i,.skeleton span { background:linear-gradient(100deg,#edf3f5 20%,#f7fafa 45%,#edf3f5 70%); background-size:250% 100%; animation:pulse 1.6s infinite; border-radius:9px }
.skeleton i { grid-row:span 2 }
.skeleton span { height:15px; width:63% }
.skeleton span:last-child { width:33% }
@keyframes pulse { to { background-position:-160% 0 } }
</style>
