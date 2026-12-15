<script setup lang="ts">
import { Moon, Sun } from '@lucide/vue'
import { ref } from 'vue'
const dark = ref(document.documentElement.classList.contains('dark'))
function change() {
  dark.value = !dark.value
  document.documentElement.classList.toggle('dark',dark.value)
  try { localStorage.setItem('codelens-theme', dark.value ? 'dark' : 'light') } catch { /* private mode */ }
}
async function toggle(event:MouseEvent) {
  if (!document.startViewTransition || matchMedia('(prefers-reduced-motion: reduce)').matches) return change()
  const rect=(event.currentTarget as HTMLElement).getBoundingClientRect()
  const x=rect.left+rect.width/2, y=rect.top+rect.height/2
  const transition=document.startViewTransition(change)
  try {
    await transition.ready
    document.documentElement.animate({
      clipPath:['circle(0px at '+x+'px '+y+'px)','circle('+Math.hypot(innerWidth,innerHeight)+'px at '+x+'px '+y+'px)'],
    }, { duration:540, easing:'cubic-bezier(.45,0,.2,1)', pseudoElement:'::view-transition-new(root)' })
  } catch { /* A second interaction can skip the transition. */ }
}
</script>
<template>
  <button type="button" class="icon theme-toggle" :title="dark ? '切换浅色模式' : '切换深色模式'"
    :aria-label="dark ? '切换浅色模式' : '切换深色模式'" @click="toggle">
    <component :is="dark ? Sun : Moon"/>
  </button>
</template>
<style scoped>
.theme-toggle svg { transition:transform .45s var(--ease); width:20px; height:20px }
.theme-toggle:hover svg { transform:rotate(-30deg) }
</style>
