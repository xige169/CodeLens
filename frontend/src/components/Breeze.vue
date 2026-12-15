<script setup lang="ts">
import { onMounted, onBeforeUnmount, ref, watch } from 'vue'
import { scenePaused } from '../scene'

const canvas = ref<HTMLCanvasElement>()
const motion = window.matchMedia('(prefers-reduced-motion: reduce)')
let cleanup: (() => void) | undefined

onMounted(() => {
  const el = canvas.value!
  const context = el.getContext('2d')
  if (!context) return
  const ctx = context
  let width = 0, height = 0, frame = 0, previous = 0, time = 0
  let inView = false, count = 0
  const motes = Array.from({length: 52}, (_, i) => ({
    x: Math.random(), y: Math.random(), phase: Math.random() * Math.PI * 2,
    depth: .28 + Math.random() ** 2, petal: i % 5 === 0,
  }))

  function draw(now: number) {
    frame = requestAnimationFrame(draw)
    if (now - previous < 32) return
    time += Math.min(50, now - previous) / 1000
    previous = now
    const night = document.documentElement.classList.contains('dark')
    ctx.clearRect(0, 0, width, height)
    const gust = Math.sin(time * .55) * 28
    for (let i=0; i<count; i++) {
      const m = motes[i]
      const angle = time * m.depth + m.phase
      const x = (m.x * width + time * m.depth * 36) % (width + 110) - 55 + gust * m.depth
      const y = height * (.32 + m.y * .68) + Math.sin(angle * .8) * 30 + Math.sin(x * .013) * 12
      ctx.save()
      ctx.translate(x,y)
      ctx.globalAlpha = .48 + .36 * Math.sin(angle * 2)
      ctx.beginPath()
      if (m.petal && !night) {
        ctx.rotate(angle)
        ctx.fillStyle = '#ff832b'
        ctx.ellipse(0,0,7*m.depth,3.6*m.depth*Math.abs(Math.cos(angle)),0,0,Math.PI*2)
      } else {
        ctx.fillStyle = night ? '#fff8ac' : '#ffffee'
        ctx.shadowColor = night ? '#ffb717' : '#fff'
        ctx.shadowBlur = night ? 9 : 3
        ctx.arc(0,0,2.5*m.depth,0,Math.PI*2)
      }
      ctx.fill()
      ctx.restore()
    }
  }
  function sync() {
    cancelAnimationFrame(frame)
    if (motion.matches) ctx.clearRect(0,0,width,height)
    else if (!scenePaused.value && inView && !document.hidden) frame = requestAnimationFrame(draw)
  }
  const size = new ResizeObserver(([entry]) => {
    const scale = Math.min(devicePixelRatio, 1.5)
    width = entry.contentRect.width
    height = entry.contentRect.height
    count = Math.min(motes.length, Math.ceil(width * height / 13500))
    el.width = width * scale
    el.height = height * scale
    ctx.setTransform(scale,0,0,scale,0,0)
  })
  const visibility = new IntersectionObserver(([entry]) => {
    inView = entry.isIntersecting
    sync()
  })
  visibility.observe(el)
  size.observe(el)
  watch(scenePaused,sync)
  motion.addEventListener('change',sync)
  document.addEventListener('visibilitychange',sync)
  cleanup = () => {
    cancelAnimationFrame(frame)
    visibility.disconnect()
    size.disconnect()
    motion.removeEventListener('change',sync)
    document.removeEventListener('visibilitychange',sync)
  }
})
onBeforeUnmount(() => cleanup?.())
</script>
<template><canvas ref="canvas" aria-hidden="true" /></template>
<style scoped>
canvas { position:absolute; inset:0; width:100%; height:100%; pointer-events:none }
</style>
