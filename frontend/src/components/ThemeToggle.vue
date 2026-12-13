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
  <button type="button" class="theme-toggle" :aria-label="dark ? '切换浅色模式' : '切换深色模式'" @click="toggle">
    <component :is="dark ? Sun : Moon"/><span>{{ dark ? '浅色模式' : '深色模式' }}</span>
    <i :class="{night:dark}"></i>
  </button>
</template>
<style scoped>
.theme-toggle,.theme-toggle:hover:not(:disabled) { color:#bfdbdf; background:transparent; border:0; padding:10px; gap:11px; font-size:13px }
.theme-toggle:hover:not(:disabled) { background:#ffffff10; color:white }
.theme-toggle svg { transition:transform .36s }
.theme-toggle:hover svg { transform:rotate(-22deg) }
i { margin-left:auto; height:17px; width:31px; border-radius:50px; background:#3b5661; padding:3px }
i:before { content:''; background:#e4f8fc; display:block; width:11px; height:11px; border-radius:50%; transition:transform .2s }
.night { background:#148778 }
.night:before { transform:translateX(14px) }
@media(max-width:960px) {
  i,span { display:none }
  .theme-toggle,.theme-toggle:hover:not(:disabled) { padding:7px; min-height:33px; background:#ffffff0b }
}
</style>
