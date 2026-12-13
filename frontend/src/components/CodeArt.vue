<template>
  <svg viewBox="0 0 480 270" aria-hidden="true" fill="none" class="code-art">
    <defs>
      <linearGradient id="glass" x2=".9" y2=".8">
        <stop stop-color="#edfffb"/><stop offset=".48" stop-color="#85efda"/><stop offset="1" stop-color="#19b2aa"/>
      </linearGradient>
      <linearGradient id="depth" x2=".8" y2=".4">
        <stop stop-color="#185776"/><stop offset=".44" stop-color="#1e9691"/><stop offset="1" stop-color="#083755"/>
      </linearGradient>
      <path id="tile" d="M147 40 Q161 32 177 35 L316 62 Q334 66 323 80 L243 164 Q234 174 214 169 L75 135 Q60 130 72 117Z"/>
    </defs>
    <g transform="translate(48 0)">
      <g v-for="i in [3,2,1]" :key="i" :transform="'translate(0 '+(i-1)*31+')'">
        <use href="#tile" y="9" fill="url(#depth)"/>
        <use href="#tile" :fill="i===1 ? 'url(#glass)' : 'url(#depth)'" stroke="#d8fff5" stroke-width="1.7"/>
        <path v-if="i>1" d="M89 135l20 5m8 2 7 2" stroke="#8bfce2" stroke-width="3" stroke-linecap="round" />
      </g>
      <g stroke="#074651" stroke-width="9" stroke-linejoin="round" stroke-linecap="round" transform="matrix(1 .22 -.78 .76 197 102)">
        <path d="M-31 -21L-53 0l22 21m62-42L53 0 31 21M10-30l-20 60"/>
      </g>
    </g>
    <g fill="url(#glass)">
      <circle cx="110" cy="71" r="12"/><circle cx="365" cy="192" r="16"/><circle cx="378" cy="44" r="6"/>
    </g>
    <path d="M69 180h18m-9-9v18m322-77h22m-11-11v22M249 12h12m-6-6v12" stroke="currentColor" stroke-width="3" stroke-linecap="round"/>
  </svg>
</template>
<style scoped>
svg { overflow:visible; color:#23af98; filter:drop-shadow(0 17px 14px #063b4840); animation:float 6s ease-in-out infinite }
@keyframes float { 50% { transform:translateY(-7px) } }
</style>
