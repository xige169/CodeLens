<script setup lang="ts">
defineProps<{ score:number|null }>()
</script>

<template>
  <div class="dial">
    <svg viewBox="0 0 160 160" aria-hidden="true">
      <g v-for="tick in 60" :key="tick" :transform="'rotate('+tick*6+' 80 80)'">
        <path :d="tick%5 ? 'M80 2v3' : 'M80 0v7'" stroke="#bfd9e4" :opacity="tick%5 ? .4 : .95"/>
      </g>
      <circle cx="80" cy="80" r="67" fill="#03192c80" stroke="#b5dbee30" stroke-width="6"/>
      <circle v-if="score!==null" class="arc" cx="80" cy="80" r="67" fill="none" pathLength="100"
        stroke="#74ecd2" stroke-width="6" stroke-dasharray="100" :stroke-dashoffset="100-score"
        transform="rotate(-90 80 80)"/>
    </svg>
    <strong data-testid="total-score">{{ score ?? '—' }}</strong>
    <span>{{ score===null ? '无综合评分' : '综合得分' }}</span>
  </div>
</template>
<style scoped>
.dial { position:relative; width:clamp(120px,11vw,156px); aspect-ratio:1; display:flex; align-items:center; justify-content:center; flex-direction:column; flex:none; isolation:isolate }
svg { width:100%; position:absolute; inset:0; z-index:-1 }
.arc { animation:measure 1.1s var(--ease) backwards }
@keyframes measure { from { stroke-dashoffset:100 } }
strong { font-size:clamp(36px,3.65vw,54px); font-weight:850; line-height:1.2; letter-spacing:-.045em; animation:enter .5s var(--ease) }
span { font-size:12px; color:#cee4ed }
@media(max-width:640px) {
  .dial { width:93px }
  strong { font-size:29px }
  span { font-size:10px }
}
</style>
