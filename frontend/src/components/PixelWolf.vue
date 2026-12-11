<script setup>
import { onMounted, onUnmounted, reactive, ref, watch } from 'vue'
import { useI18n } from 'vue-i18n'
import { WOLF_SIZE } from '../wolf-sprite.js'
import { iconPath, reactionIcons } from '../reaction-icons'
import { HOWL_SECONDS, playHowl } from '../sound'
import { announceHowl, howlToPack, joinPack } from '../pack-howls'
import { registerWolf, treats, unregisterWolf } from '../wolf-treats'
import WolfSprite from './WolfSprite.vue'

// The wolf wanders the hero, sits down to pant, now and then chases its own
// tail in a few quick circles, and howls "Awoooo!" when clicked or fed. Frames come from
// tools/wolf_sprite.py.
const { t } = useI18n({ useScope: 'global' })

const SCALE = 8 // CSS pixels per sprite pixel
const SPRITE = WOLF_SIZE * SCALE
const STEP = SCALE // distance per walking tick: one sprite pixel
const TICK = 150 // milliseconds per walking frame
const WALK_CYCLE = ['1', '0', '2', '0']

const stage = ref(null)
const actor = ref(null)
const hearts = ref([])
const heartPath = iconPath(reactionIcons.HEART)
let looking
let nextHeart = 0
const wolf = reactive({ x: 0, y: 0, frame: 'sit', mirrored: false })
const barking = ref(false)
let lastDistant = 0
let leavePack
let bounds = { width: 0, height: 0 }
let timer
let reducedMotion
let resizeObserver
let visibilityObserver
let onScreen = true

const snap = (value) => Math.round(value / STEP) * STEP
const randomBetween = (min, max) => min + Math.random() * (max - min)

function later(milliseconds, next) {
  clearTimeout(timer)
  timer = setTimeout(next, milliseconds)
}

function measure() {
  const box = stage.value.getBoundingClientRect()
  bounds = { width: Math.max(0, box.width - SPRITE), height: Math.max(0, box.height - SPRITE) }
  wolf.x = Math.min(wolf.x, snap(bounds.width))
  wolf.y = Math.min(wolf.y, snap(bounds.height))
}

function idle() {
  if (reducedMotion.matches) return
  // Pause the little world while it is off screen or the tab is hidden.
  if (!onScreen || document.hidden) return later(1000, idle)
  const roll = Math.random()
  if (roll < 0.4) pant(walk)
  else if (roll < 0.6) chaseTail(walk)
  else later(randomBetween(1200, 3000), walk)
}

// Sit and pant: the tongue goes in and out a little.
function pant(next) {
  let breaths = 0
  const breathe = () => {
    wolf.frame = breaths % 2 ? 'pant1' : 'pant0'
    breaths += 1
    if (breaths < 16) later(260, breathe)
    else {
      wolf.frame = 'sit'
      later(randomBetween(800, 1600), next)
    }
  }
  breathe()
}

// Run two quick laps of a small oval, like a dog chasing its own tail. The
// oval starts at the wolf's spot and lies on the side where there is room.
function chaseTail(next) {
  const radius = { x: STEP * 4, y: STEP * 2 }
  const side = wolf.x + radius.x * 2 <= bounds.width ? 1 : -1
  const center = {
    x: wolf.x + side * radius.x,
    y: Math.min(Math.max(wolf.y, radius.y), bounds.height - radius.y),
  }
  const start = side > 0 ? Math.PI : 0
  const steps = 12
  let step = 0
  const run = () => {
    step += 1
    const angle = start + (step / steps) * Math.PI * 2
    const x = snap(center.x + Math.cos(angle) * radius.x)
    wolf.mirrored = x < wolf.x || (x === wolf.x && wolf.mirrored)
    wolf.x = x
    wolf.y = snap(center.y + Math.sin(angle) * radius.y)
    wolf.frame = `walk${WALK_CYCLE[step % 4]}`
    if (step < steps * 2) later(90, run)
    else {
      wolf.frame = 'sit'
      later(randomBetween(800, 1500), next)
    }
  }
  run()
}

// Walk to a random spot: first along x, then along y, like an RPG character.
// The sprite faces right; it is mirrored while it heads left, and keeps facing
// the same way when it walks up or down.
function walk() {
  const target = { x: snap(Math.random() * bounds.width), y: snap(Math.random() * bounds.height) }
  let cycle = 0
  const move = () => {
    const dx = target.x - wolf.x
    const dy = target.y - wolf.y
    if (!dx && !dy) {
      wolf.frame = 'sit'
      return later(500, idle)
    }
    if (dx) {
      wolf.x += Math.sign(dx) * Math.min(STEP, Math.abs(dx))
      wolf.mirrored = dx < 0
    } else {
      wolf.y += Math.sign(dy) * Math.min(STEP, Math.abs(dy))
    }
    wolf.frame = `walk${WALK_CYCLE[cycle % 4]}`
    cycle += 1
    later(TICK, move)
  }
  move()
}

// While a bone from the HUD bag is dragged, the wolf stops, turns to it and pants.
function lookAt(bone) {
  const box = actor.value?.getBoundingClientRect()
  if (box) wolf.mirrored = bone.x < box.left + box.width / 2
}
watch(
  () => treats.drag,
  (bone, before) => {
    if (bone && !before) {
      clearTimeout(timer)
      let breaths = 0
      clearInterval(looking)
      looking = setInterval(() => {
        wolf.frame = breaths++ % 2 ? 'pant1' : 'pant0'
      }, 220)
    }
    if (bone) lookAt(bone)
    if (!bone && before) {
      clearInterval(looking)
      wolf.frame = 'sit'
      later(900, idle)
    }
  },
)
// A bone given: a happy hop and a few pixel hearts rising from the wolf.
watch(
  () => treats.fed,
  () => {
    const batch = [0, 1, 2].map((index) => ({ id: nextHeart++, index }))
    hearts.value = [...hearts.value, ...batch]
    setTimeout(() => {
      const gone = new Set(batch.map((heart) => heart.id))
      hearts.value = hearts.value.filter((heart) => !gone.has(heart.id))
    }, 1800)
    howl(500)
  },
)

// Mouth open, "Awoooo!" in the bubble and the chiptune howl, then sit.
function howl(rest = 800) {
  clearInterval(looking)
  clearTimeout(timer)
  wolf.frame = 'woof'
  barking.value = true
  playHowl()
  // Its number in the pack appears in the HUD corner once the server has counted it.
  howlToPack().then((total) => total && announceHowl({ kind: 'own', number: total }))
  later(HOWL_SECONDS * 1000, () => {
    barking.value = false
    wolf.frame = 'sit'
    later(rest, idle)
  })
}

// Another visitor's wolf howled: a message in the HUD corner and a quieter howl (at
// most one every few seconds, so a busy pack does not turn into noise).
function heardOther() {
  announceHowl({ kind: 'other' })
  if (Date.now() - lastDistant > 6000 && !document.hidden) {
    lastDistant = Date.now()
    playHowl({ distant: true })
  }
}

onMounted(() => {
  leavePack = joinPack(heardOther)
  reducedMotion = window.matchMedia('(prefers-reduced-motion: reduce)')
  measure()
  // Start near the middle of the meadow.
  wolf.x = snap(bounds.width / 2)
  wolf.y = snap(bounds.height / 2)
  resizeObserver = new ResizeObserver(measure)
  resizeObserver.observe(stage.value)
  visibilityObserver = new IntersectionObserver(([entry]) => {
    onScreen = entry.isIntersecting
  })
  visibilityObserver.observe(stage.value)
  registerWolf(actor.value)
  later(1500, idle)
})
onUnmounted(() => {
  leavePack?.()
  unregisterWolf(actor.value)
  clearInterval(looking)
  clearTimeout(timer)
  resizeObserver?.disconnect()
  visibilityObserver?.disconnect()
})
</script>

<template>
  <div ref="stage" class="wolf-meadow">
    <div
      ref="actor"
      class="wolf-actor"
      :style="{ transform: `translate(${wolf.x}px, ${wolf.y}px)`, width: `${SPRITE}px` }"
    >
      <span class="wolf-shadow" aria-hidden="true"></span>
      <button
        type="button"
        class="wolf-button"
        :aria-label="t('home.wolf')"
        data-sound="none"
        @click="howl()"
      >
        <WolfSprite
          :frame="wolf.frame"
          :class="{
            'is-mirrored': wolf.mirrored,
            'is-barking': barking || hearts.length > 0,
          }"
        />
      </button>
      <svg
        v-for="heart in hearts"
        :key="heart.id"
        class="wolf-heart"
        :class="`is-heart-${heart.index}`"
        viewBox="0 0 9 9"
        shape-rendering="crispEdges"
        aria-hidden="true"
      >
        <path :d="heartPath" />
      </svg>
      <span v-if="barking" class="woof-bubble" aria-hidden="true">Awoooo!</span>
    </div>
    <span class="is-sr-only" aria-live="polite">{{
      barking ? 'Awoooo!' : hearts.length ? t('bag.thanks') : ''
    }}</span>
  </div>
</template>

<style scoped>
/* The area the wolf wanders in; it has no background of its own. */
.wolf-meadow {
  position: relative;
  width: 100%;
  aspect-ratio: 5 / 4;
  max-width: 460px;
  margin: 0 auto;
  /* Not clipped: the speech bubble may rise above the top edge. */
  overflow: visible;
}
.wolf-actor {
  position: absolute;
  top: 0;
  left: 0;
}
.wolf-shadow {
  position: absolute;
  left: 22%;
  right: 22%;
  bottom: -3%;
  height: 8%;
  background: radial-gradient(closest-side, rgb(6 4 18 / 40%) 96%, transparent 100%);
}
.wolf-button {
  position: relative;
  display: block;
  width: 100%;
  padding: 0;
  border: 0;
  background: none;
  cursor: pointer;
}
.wolf-button svg {
  display: block;
  width: 100%;
  height: auto;
}
.wolf-button svg.is-mirrored {
  transform: scaleX(-1);
}
.wolf-button svg.is-barking {
  animation: wolf-hop 300ms steps(2) 1;
}
/* A pixel speech bubble above the wolf's head: light fill, dark ink in both themes. */
.woof-bubble {
  position: absolute;
  bottom: calc(100% + 12px);
  left: 50%;
  translate: -50% 0;
  padding: 0.15rem 0.7rem 0.3rem;
  background: var(--bubble-fill, var(--px-text, #eae6ff));
  color: var(--px-ink, #0c0a1c);
  font-size: 1.3rem;
  font-weight: 700;
  line-height: 1.3;
  white-space: nowrap;
  pointer-events: none;
  box-shadow:
    0 -4px 0 0 var(--px-ink, #0c0a1c),
    0 4px 0 0 var(--px-ink, #0c0a1c),
    -4px 0 0 0 var(--px-ink, #0c0a1c),
    4px 0 0 0 var(--px-ink, #0c0a1c);
}
/* In the light theme --px-text is the dark ink itself, so the page hands the
   bubble its light panel color instead. */
:global(.is-retro[data-theme='light']) {
  --bubble-fill: var(--px-panel);
}
/* The bubble's tail: two stepped squares pointing down at the wolf. */
.woof-bubble::before,
.woof-bubble::after {
  content: '';
  position: absolute;
  left: 50%;
  background: var(--bubble-fill, var(--px-text, #eae6ff));
  box-shadow:
    4px 0 0 0 var(--px-ink, #0c0a1c),
    -4px 0 0 0 var(--px-ink, #0c0a1c),
    0 4px 0 0 var(--px-ink, #0c0a1c);
}
.woof-bubble::before {
  bottom: -8px;
  width: 12px;
  height: 8px;
  translate: -50% 0;
}
.woof-bubble::after {
  bottom: -14px;
  width: 4px;
  height: 6px;
  translate: -50% 0;
}
/* Uses translate, not transform, so the hop keeps the mirroring (scaleX) intact. */
@keyframes wolf-hop {
  50% {
    translate: 0 -8px;
  }
}
/* Hearts rise from the wolf's head, one after another, and fade. */
.wolf-heart {
  position: absolute;
  top: 10%;
  width: 18%;
  fill: var(--px-berry, #e0607e);
  filter: drop-shadow(3px 3px 0 rgb(12 10 28 / 55%));
  pointer-events: none;
  opacity: 0;
  animation: wolf-heart 1.4s steps(7) forwards;
}
.wolf-heart.is-heart-0 {
  left: 30%;
}
.wolf-heart.is-heart-1 {
  left: 50%;
  animation-delay: 200ms;
}
.wolf-heart.is-heart-2 {
  left: 16%;
  animation-delay: 400ms;
}
@keyframes wolf-heart {
  0% {
    opacity: 1;
    translate: 0 0;
  }
  70% {
    opacity: 1;
  }
  100% {
    opacity: 0;
    translate: 0 -90px;
  }
}
@media (prefers-reduced-motion: reduce) {
  .wolf-button svg.is-barking {
    animation: none;
  }
  .wolf-heart {
    animation: wolf-heart-still 1.4s steps(1) forwards;
  }
  @keyframes wolf-heart-still {
    0% {
      opacity: 1;
    }
    100% {
      opacity: 0;
    }
  }
}
</style>
