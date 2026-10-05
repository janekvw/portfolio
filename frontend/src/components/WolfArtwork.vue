<script setup>
import { onMounted, onUnmounted, ref } from 'vue'

const artwork = ref(null)
const visible = ref(false)
let observer

onMounted(() => {
  // On mobile the wolf starts below the fold: wait until it can actually be seen.
  observer = new IntersectionObserver(
    (entries) => {
      if (!entries.some((entry) => entry.isIntersecting)) return
      visible.value = true
      observer.disconnect()
    },
    { threshold: 0.2 },
  )
  observer.observe(artwork.value)
})

onUnmounted(() => observer?.disconnect())
</script>

<template>
  <div ref="artwork" class="wolf-art" :class="{ 'is-visible': visible }" aria-hidden="true">
    <svg viewBox="0 0 400 460" xmlns="http://www.w3.org/2000/svg" focusable="false">
      <defs>
        <linearGradient id="wolf-silver" x1="0" y1="0" x2="1" y2="1">
          <stop stop-color="#d8e7eb" />
          <stop offset="0.5" stop-color="#7c9aa9" />
          <stop offset="1" stop-color="#283e4e" />
        </linearGradient>
        <linearGradient id="wolf-shadow" x1="0" y1="0" x2="1" y2="1">
          <stop stop-color="#4b6678" />
          <stop offset="1" stop-color="#162530" />
        </linearGradient>
        <linearGradient id="wolf-fade" x1="0" y1="0" x2="0" y2="1">
          <stop offset="0.55" stop-color="white" />
          <stop offset="0.85" stop-color="black" />
        </linearGradient>
        <mask id="wolf-mask">
          <rect width="400" height="460" fill="url(#wolf-fade)" />
        </mask>
      </defs>
      <!-- Broad planes and broken contours suggest fur without outlining every hair. -->
      <g mask="url(#wolf-mask)">
        <path
          d="M74 339 99 268 89 223 115 155 111 59 179 126 224 115 282 47 272 165 292 209 345 247 326 278 286 298 275 353 291 399 89 399Z"
          fill="url(#wolf-shadow)"
        />
        <path d="M115 155 111 59 179 126 157 173Z" fill="url(#wolf-silver)" />
        <path d="M126 94 159 134 131 150Z" fill="#253c4c" />
        <path d="M224 115 282 47 272 165 253 152Z" fill="#88a4b1" />
        <path d="M250 126 270 78 261 147Z" fill="#344d5f" />
        <path
          d="M115 155 179 126 224 115 253 152 217 200 155 219 89 223Z"
          fill="url(#wolf-silver)"
        />
        <path d="M179 126 157 173 155 219 217 200Z" fill="#bdd1d8" opacity="0.65" />
        <path d="M253 152 272 165 292 209 258 233 217 200Z" fill="#6f8e9e" />
        <path d="M155 219 217 200 258 233 232 278 183 269Z" fill="#344f61" />
        <path d="M218 205 241 205 250 212 243 223 223 225 213 217Z" fill="#142731" />
        <path d="M258 233 292 209 345 247 302 253 267 270Z" fill="#b1c8d0" />
        <path d="M321 242 345 247 335 262 317 256Z" fill="#152630" />
        <path d="M267 270 302 253 326 278 286 298 232 278Z" fill="#7693a1" />
        <path d="M270 274 310 273 326 278 288 285Z" fill="#203644" />
        <path
          d="M89 223 155 219 183 269 232 278 185 336 114 357 135 302 99 314 109 277Z"
          fill="url(#wolf-silver)"
        />
        <path d="M155 219 153 283 185 336 232 278 183 269Z" fill="#9cb8c3" opacity="0.6" />
        <path d="M185 336 232 278 286 298 275 353 291 399 151 399Z" fill="url(#wolf-shadow)" />
        <path d="M114 357 185 336 151 399 89 399Z" fill="#708f9f" opacity="0.5" />
        <path d="M74 339 114 357 89 399Z" fill="#708f9f" opacity="0.5" />
        <path d="M74 339 89 399 58 377Z" fill="#708f9f" opacity="0.5" />
        <path
          d="M111 59 179 126 224 115M282 47 272 165M115 155 89 223M99 268 74 339"
          fill="none"
          stroke="#d9e8eb"
          stroke-opacity="0.55"
          stroke-width="1"
        />
      </g>
    </svg>
  </div>
</template>

<style scoped>
.wolf-art {
  position: relative;
  isolation: isolate;
  width: 100%;
  max-width: 420px;
  margin-inline: auto;
}
.wolf-art::before {
  content: '';
  position: absolute;
  inset: 8% -12% 2%;
  z-index: -1;
  background: radial-gradient(ellipse, var(--wolf-halo), transparent 68%);
}
:global([data-theme='light'] .wolf-art::before) {
  background: none;
}
svg {
  display: block;
  width: 100%;
  height: auto;
  animation: wolf-arrive 1800ms cubic-bezier(0.25, 0.1, 0.25, 1) 250ms both paused;
}
.is-visible svg {
  animation-play-state: running;
}
@keyframes wolf-arrive {
  from {
    opacity: 0;
    transform: translateY(28px) scale(0.96);
  }
  to {
    opacity: 1;
    transform: none;
  }
}
@media (prefers-reduced-motion: reduce) {
  svg {
    animation: none;
  }
}
</style>
