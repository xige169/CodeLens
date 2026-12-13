<template>
  <svg aria-hidden="true" viewBox="0 0 900 240" preserveAspectRatio="none" fill="none" class="flow">
    <path v-for="n in 38" :key="n" :d="'M0 '+(160+n*3)+' C300 '+(290-n*6)+' 400 '+(-110+n*9)+' 640 '+(112+n*3)+' S840 '+(120-n*4)+' 950 '+(30+n*2)" stroke="currentColor" stroke-width=".85"/>
  </svg>
</template>
<style scoped>
.flow { position:absolute; inset:0; height:100%; width:100%; color:#099e8f36; pointer-events:none; mask-image:linear-gradient(90deg,transparent 4%,#000 70%) }
</style>
