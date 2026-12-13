<script setup lang="ts">
// Reuse a small silhouette at varied heights to give each ridge its own treeline.
function forest(count: number, x: number, width: number, floor: (x:number) => number, size: number) {
  return Array.from({ length: count }, (_, i) => {
    const jitter = Math.sin(i * 73.64)
    const position = x + width * (i + jitter * .28) / count
    return 'translate(' + position + ' ' + floor(position) + ') scale(' + size * (.65 + jitter * .34) + ')'
  })
}
const east = forest(60, 683, 228, x => 210 - (x - 683) * .24 + 4 * Math.sin(x / 17), .5)
const west = forest(56, 212, 235, x => 168 + (x - 212) * .18 + 3 * Math.sin(x / 20), .42)
const near = forest(23, 764, 155, x => 259 - (x - 764) * .36, 1.1)
</script>

<template>
  <svg class="landscape" viewBox="0 0 900 258" preserveAspectRatio="none" fill="none" aria-hidden="true">
    <defs>
      <linearGradient id="sky" x2="0" y2="1">
        <stop stop-color="var(--sky)"/><stop offset=".58" stop-color="var(--horizon)"/>
      </linearGradient>
      <linearGradient id="alps" x2=".12" y2="1">
        <stop stop-color="var(--summit)"/><stop offset="1" stop-color="var(--haze)"/>
      </linearGradient>
      <linearGradient id="lake" x2="0" y2="1">
        <stop stop-color="var(--glints)"/><stop offset="1" stop-color="var(--water)"/>
      </linearGradient>
      <radialGradient id="glow">
        <stop stop-color="var(--sun)" stop-opacity=".94"/><stop offset="1" stop-color="var(--sun)" stop-opacity="0"/>
      </radialGradient>
      <path id="pine" d="M0 1h-9l4-8-9 2 7-10-4 1 6-11-4 2 5-11-2 1L0-53 6-33l-2-1 5 11-4-2 6 11-4-1 7 10-9-2 4 8Z"/>
      <path id="swift" d="M-10 -4Q-2 -5 0 1Q4 -4 11 -2Q5 -2 0 4Q-4 -3 -10 -4Z"/>
    </defs>
    <rect width="900" height="258" fill="url(#sky)"/>
    <g class="stars" fill="#c5ffff">
      <circle v-for="i in 46" :key="i" :cx="200 + (i*373)%700" :cy="(i*i*19)%130" :r="i%4===0 ? 1.1 : .65"/>
    </g>
    <circle cx="491" cy="98" r="177" fill="url(#glow)"/>
    <circle cx="491" cy="98" r="44" fill="var(--sun)"/>
    <circle cx="491" cy="98" r="55" stroke="var(--sun)" stroke-opacity=".65"/>
    <g class="clouds" fill="var(--cloud)">
      <path d="M225 77q14-5 32-5 14-13 30-7 26-33 59-6 23-2 36 10 28-2 58 8Z"/>
      <path d="M657 51q20-8 45-7 15-11 32-8 31-29 61-3 19-2 34 11l39 7Z"/>
      <path d="M350 104q84-4 106-4l34 4zM730 88l68-8 82 8z"/>
    </g>
    <g class="flight" fill="var(--distant)">
      <use href="#swift" transform="translate(394 45) rotate(-11) scale(.9)"/>
      <use href="#swift" transform="translate(419 57) scale(.58)"/>
      <use href="#swift" transform="translate(363 54) rotate(17) scale(.45)"/>
    </g>
    <path fill="var(--haze)" d="M0 142L219 95l40 10 35-14 33 10 26-3 59 33 60-26 36 4 43-23 68 46 80-32 49 5 28-33 44 19 19-5 61-28v142H0Z"/>
    <path fill="var(--faint)" d="M704 145l68-67 7 7 18-11 12 9 15-3 8-16 26-15 42 25v92Z"/>
    <path fill="var(--snow)" d="M830 69l28-20 25 15-26-8-8 9-3-4-19 17Z"/>
    <path fill="url(#alps)" d="M251 187l74-68 14 1 35-28 33 31 32 17 67-34 13-1 26-24 16 8 20-13 10 2 26-25 14-7 21 12 16 20 17 7 31 25 18-3 30 26 41 17 54 37Z"/>
    <path fill="var(--facet)" d="M631 46l-8 28-30 38-19 8-50 46 56-26 23-1 34-30 7-15 29 38 7 3 17 26 67-28-29-26-20 4-31-26-16-7-16-20Z"/>
    <path fill="var(--shadow)" opacity=".47" d="M631 46l34 43 14 5 34 45-42-28-4-10-10 1-13-8 12 27-20-12-13 3 15-29Z"/>
    <path fill="var(--snow)" d="M528 108l17-27 16 8 20-13 10 2 26-25 14-7 21 12 16 20 17 7 31 25-39-18-12-12-6 2-11-13-4 2-13-18-9 23-15 7-27 27 14-25-7 4-5-8-24 18-10-8Z"/>
    <path fill="var(--snow)" opacity=".75" d="M344 119l30-27 33 31-30-19-6 6-2-5ZM606 104l-23 23 12-4 19-24Z"/>
    <g class="flag">
      <path d="M631 47V12" stroke="#183d49" stroke-width="2.4" stroke-linecap="round"/>
      <path fill="#fe643c" d="M632 13c12-6 20 7 35 2l-6 8 5 7c-12 5-21-8-34-2Z"/>
    </g>
    <path fill="var(--middle)" d="M0 116Q266 100 334 138T454 153L482 146Q606 181 662 150T764 122L842 92L900 97V202H0Z"/>
    <path fill="var(--distant)" opacity=".82" d="M900 107l-54 4-41 18-27 6-37 22-59 7-40 17-51 9h309ZM134 113l139 18 62 24 88 8 87 19 73 16H134Z"/>
    <path fill="url(#lake)" d="M0 188h900v70H0Z"/>
    <path fill="var(--glints)" opacity=".63" d="M421 191l110 11-8 6 108 9-67 8 98 33H477l-67-26 89-13-62-15Z"/>
    <g class="light" stroke="var(--snow)" stroke-linecap="round">
      <path v-for="i in 42" :key="i" :d="'M'+ (397+i*129%314)+' '+ (192+i*23%64)+'h'+(8+i*11%37)"/>
    </g>
    <g fill="var(--coast)">
      <path d="M900 150L790 178l-72 16-40 5-19 7 63 5 178 6ZM167 143l125 24 144 29 48 9-31 6-286 8Z"/>
      <use v-for="(t,i) in east" :key="'r'+i" href="#pine" :transform="t"/>
      <use v-for="(t,i) in west" :key="'l'+i" href="#pine" :transform="t"/>
    </g>
    <g class="boat">
      <path fill="var(--shore)" d="M551 220h32l-6 5h-21Z"/>
      <path fill="var(--snow)" d="M566 218h-13l13-24Z"/>
      <path fill="#ff8655" d="M568 218h12l-12-18Z"/>
      <path d="M555 228h25m-17 3h11" stroke="var(--shore)" opacity=".5"/>
    </g>
    <g fill="var(--shore)">
      <path d="M900 177l-40 12-67 31-60 8-26 9-63 11-25 10h281ZM0 169l236 8 58 19 113 33 41 29H0Z"/>
      <use v-for="(t,i) in near" :key="i" href="#pine" :transform="t"/>
      <use href="#pine" transform="translate(871 217) scale(2)"/>
      <use href="#pine" transform="translate(836 226) scale(1.43)"/>
      <use href="#pine" transform="translate(346 237) scale(1.38)"/>
      <use href="#pine" transform="translate(376 248) scale(1.7)"/>
      <use href="#pine" transform="translate(388 243) scale(.95)"/>
    </g>
    <path fill="var(--sand)" d="M900 225l-76 1-93 21 66-6-74 17h177Z"/>
  </svg>
</template>

<style scoped>
.landscape {
  --sky:#86d5e5; --horizon:#ffefce; --sun:#fff9d7; --cloud:#fffcdfac; --snow:#fffde9;
  --summit:#4f9fb0; --haze:#bddfce; --faint:#8fbeba; --facet:#448ca7; --shadow:#36758b;
  --middle:#60aea8; --distant:#348c91; --coast:#126875; --shore:#0c4153; --sand:#24696b;
  --glints:#e7ffdc; --water:#4cb9b6;
  position:absolute; right:0; top:0; width:81%; height:100%; mask-image:linear-gradient(90deg,transparent,#000 23%); pointer-events:none;
}
.stars { opacity:0 }
:global(html.dark .landscape) {
  --sky:#132441; --horizon:#62759b; --sun:#e8fbff; --cloud:#adcdef26; --snow:#c5e7fd;
  --summit:#436d98; --haze:#516291; --faint:#486388; --facet:#29416c; --shadow:#132e57;
  --middle:#264b68; --distant:#183d58; --coast:#0c3046; --shore:#081e32; --sand:#174053;
  --glints:#5894ae; --water:#123d65;
}
:global(html.dark .landscape .stars) { opacity:.9 }
.clouds { animation:drift 22s ease-in-out infinite alternate }
.flight { animation:glide 13s ease-in-out infinite alternate }
.boat { animation:sail 20s ease-in-out infinite alternate }
.light { animation:twinkle 3s ease-in-out infinite alternate }
.flag path:last-child { transform-origin:632px 15px; animation:wave 1.8s ease-in-out infinite alternate }
@keyframes drift { to { transform:translateX(-50px) } }
@keyframes glide { to { transform:translate(65px,-13px) } }
@keyframes sail { to { transform:translate(65px,-5px) } }
@keyframes twinkle { from { opacity:.24 } to { opacity:.86 } }
@keyframes wave { to { transform:skewY(6deg) scaleX(.87) } }
</style>
