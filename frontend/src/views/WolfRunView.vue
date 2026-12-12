<script setup>
import { computed, nextTick, onMounted, onUnmounted, ref } from 'vue'
import { useI18n } from 'vue-i18n'
import CountryFlag from '../components/CountryFlag.vue'
import { playHowl, playSound } from '../sound'
import { visitorId } from '../visitor-id'
import { createRun, TICKS_PER_SECOND } from '../wolf-run'
import { drawScene, VIEW_HEIGHT } from '../wolf-run-art'
import { createGameMusic } from '../wolf-run-music'

const MAX_TOGGLES = 20_000
const NAME_KEY = 'wolf-run-name'
const BEST_KEY = 'wolf-run-best'
const FLAG_KEY = 'wolf-run-flag'
// Tells players with the same name apart.
const PLAYER_KEY = 'wolf-run-player'
const { t, locale } = useI18n({ useScope: 'global' })
const stage = ref(null)
const screen = ref(null)
const nameField = ref(null)
// ready, starting, playing or over
const state = ref('ready')
const score = ref(0)
const best = ref(0)
const name = ref('')
// The run the server started; without one the game still works, but keeps no score.
const runId = ref(null)
// The country the server sees, if any, and whether the player wants to show its flag.
const country = ref(null)
const flag = ref(true)
const saving = ref(false)
const saveError = ref('')
const saved = ref(null)
const scores = ref(null)
const scoresFailed = ref(false)
let run = createRun(7)
let width = 360
let held = false
let queue = []
let toggles = []
let frame
let before
let left = 0
let endedAt = 0
let collected = 0
let gone = false
let observer
const music = createGameMusic(() => run.speed)

const canSave = computed(() => state.value === 'over' && runId.value && !saved.value)
const isMine = (entry) =>
  saved.value &&
  entry.number === saved.value.number &&
  entry.name.toLowerCase() === saved.value.name.toLowerCase()
const number = (value) => new Intl.NumberFormat(locale.value).format(value)

function stored(key) {
  try {
    return localStorage.getItem(key)
  } catch {
    return null
  }
}
function store(key, value) {
  try {
    localStorage.setItem(key, value)
  } catch {
    // Without storage the name and record last for this visit.
  }
}

function draw() {
  const context = screen.value?.getContext('2d')
  if (context) drawScene(context, width, run)
}
// A narrow screen shows a shorter piece of forest, so the wolf does not become tiny.
function resize() {
  const wanted = stage.value.clientWidth < 600 ? 260 : 360
  if (wanted !== width || screen.value.width !== wanted) {
    width = wanted
    screen.value.width = wanted
  }
  draw()
}

async function loadScores() {
  try {
    const response = await fetch('/api/game/scores', { cache: 'no-store' })
    if (!response.ok) throw new Error(`Scores failed with ${response.status}`)
    scores.value = await response.json()
    scoresFailed.value = false
  } catch {
    scoresFailed.value = scores.value === null
  }
}

async function start() {
  if (state.value === 'starting' || state.value === 'playing') return
  state.value = 'starting'
  saved.value = null
  saveError.value = ''
  stage.value.focus({ preventScroll: true })
  stage.value.scrollIntoView({ block: 'nearest' })
  let course
  try {
    const response = await fetch('/api/game/runs', {
      method: 'POST',
      signal: AbortSignal.timeout(4000),
    })
    if (!response.ok) throw new Error(`Run failed with ${response.status}`)
    course = await response.json()
  } catch {
    course = { id: null, seed: Math.floor(Math.random() * 2 ** 31) }
  }
  if (gone) return
  runId.value = course.id
  country.value = course.country ?? null
  run = createRun(course.seed)
  held = false
  queue = []
  toggles = []
  left = 0
  collected = 0
  score.value = 0
  before = performance.now()
  state.value = 'playing'
  if (!document.hidden) music.start()
  frame = requestAnimationFrame(loop)
}

function loop(now) {
  // After a hiccup or a hidden tab the run goes on where it was instead of jumping ahead.
  left += Math.min(100, Math.max(0, now - before))
  before = now
  const tick = 1000 / TICKS_PER_SECOND
  while (left >= tick && !run.over) {
    left -= tick
    // At most one change per tick, so even a very quick tap counts and is recorded.
    if (queue.length) {
      held = queue.shift()
      toggles.push(run.tick)
    }
    const grounded = run.velocity === 0
    run.step(held)
    if (grounded && run.velocity > 0) playSound('jump')
  }
  if (run.collected > collected) playSound('bone')
  collected = run.collected
  score.value = run.score
  draw()
  if (run.over) end()
  else frame = requestAnimationFrame(loop)
}

function end() {
  state.value = 'over'
  endedAt = performance.now()
  music.stop()
  playSound('crash')
  if (run.score > best.value) {
    best.value = run.score
    store(BEST_KEY, run.score)
  }
  // Not on a phone, where it would open the keyboard; and not at once, so the last
  // jumps do not end up in the name.
  if (runId.value && window.matchMedia('(hover: hover)').matches)
    setTimeout(() => canSave.value && nameField.value?.focus(), 500)
}

async function save() {
  name.value = name.value.trim()
  if (!name.value || saving.value) return
  saving.value = true
  saveError.value = ''
  try {
    const response = await fetch('/api/game/scores', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({
        run: runId.value,
        player: visitorId(PLAYER_KEY),
        name: name.value,
        flag: Boolean(country.value) && flag.value,
        toggles,
      }),
      signal: AbortSignal.timeout(15000),
    })
    if (response.status === 400) {
      saveError.value = 'game.nameError'
      return
    }
    if (!response.ok) throw new Error(`Saving failed with ${response.status}`)
    saved.value = await response.json()
    scores.value = saved.value.scores
    scoresFailed.value = false
    store(NAME_KEY, name.value)
    if (country.value) store(FLAG_KEY, flag.value)
    if (saved.value.rank <= 10) playHowl()
    await nextTick()
    stage.value?.focus({ preventScroll: true })
  } catch {
    saveError.value = 'game.saveError'
  } finally {
    saving.value = false
  }
}

function change(down) {
  const last = queue.length ? queue.at(-1) : held
  // Room for the release that belongs to a press.
  if (last !== down && toggles.length + queue.length < MAX_TOGGLES) queue.push(down)
}
function press() {
  if (state.value === 'playing') change(true)
  else if (state.value === 'ready') start()
  // An unsaved score is not lost by one jump too many; the button does start again.
  else if (state.value === 'over' && !canSave.value && performance.now() - endedAt > 500) start()
}
function release() {
  if (state.value === 'playing') change(false)
}
const isJump = (event) => event.code === 'Space' || event.code === 'ArrowUp'
function onKeydown(event) {
  if (!isJump(event) || event.ctrlKey || event.metaKey || event.altKey) return
  if (event.target.closest?.('input, textarea, select, [contenteditable]')) return
  // Outside a run, space keeps working on the button or link that has focus.
  if (state.value !== 'playing' && event.target.closest?.('a, button')) return
  event.preventDefault()
  if (!event.repeat) press()
}
function onKeyup(event) {
  if (isJump(event)) release()
}
function onPointer(event) {
  if (event.button || event.target.closest('button')) return
  event.preventDefault()
  stage.value.focus({ preventScroll: true })
  press()
}

// The run itself waits while the tab is hidden, so the music does too.
function onVisibility() {
  if (document.hidden) music.stop()
  else if (state.value === 'playing') music.start()
}

onMounted(() => {
  name.value = stored(NAME_KEY)?.slice(0, 12) ?? ''
  flag.value = stored(FLAG_KEY) !== 'false'
  best.value = Number.parseInt(stored(BEST_KEY), 10) || 0
  observer = new ResizeObserver(resize)
  observer.observe(stage.value)
  resize()
  loadScores()
  window.addEventListener('keydown', onKeydown)
  window.addEventListener('keyup', onKeyup)
  window.addEventListener('pointerup', release)
  window.addEventListener('pointercancel', release)
  window.addEventListener('blur', release)
  document.addEventListener('visibilitychange', onVisibility)
})
onUnmounted(() => {
  gone = true
  cancelAnimationFrame(frame)
  music.stop()
  observer?.disconnect()
  window.removeEventListener('keydown', onKeydown)
  window.removeEventListener('keyup', onKeyup)
  window.removeEventListener('pointerup', release)
  window.removeEventListener('pointercancel', release)
  window.removeEventListener('blur', release)
  document.removeEventListener('visibilitychange', onVisibility)
})
</script>

<template>
  <main class="section game-page">
    <div class="container is-max-desktop">
      <h1 class="title is-1">{{ t('game.heading') }}</h1>
      <p id="game-keys" class="is-size-5 mb-5">{{ t('game.description') }}</p>
      <div
        ref="stage"
        class="game-stage"
        tabindex="0"
        role="application"
        :aria-label="t('game.name')"
        aria-describedby="game-keys"
        @pointerdown="onPointer"
        @contextmenu.prevent
      >
        <canvas ref="screen" :height="VIEW_HEIGHT" aria-hidden="true"></canvas>
        <p class="game-score" aria-hidden="true">
          <span v-if="best">{{ t('game.best', { score: number(best) }) }}</span>
          <span>{{ number(score) }}</span>
        </p>
        <div v-if="state === 'ready' || state === 'over'" class="game-overlay">
          <p v-if="state === 'over'" class="game-result">
            {{ t('game.over', { score: number(score) }) }}
          </p>
          <button type="button" class="button is-primary" @click="start">
            {{ t(state === 'over' ? 'game.again' : 'game.start') }}
          </button>
        </div>
      </div>
      <p class="is-sr-only" role="status">
        {{ state === 'over' ? t('game.over', { score: number(score) }) : '' }}
      </p>
      <form v-if="canSave" class="game-form pixel-panel" @submit.prevent="save">
        <label class="label" for="game-name">{{ t('game.nameLabel') }}</label>
        <div class="game-form-row">
          <input
            id="game-name"
            ref="nameField"
            v-model="name"
            class="input"
            maxlength="12"
            autocomplete="nickname"
            spellcheck="false"
            required
            :aria-invalid="saveError === 'game.nameError'"
            :aria-describedby="saveError ? 'game-save-error' : undefined"
          />
          <button type="submit" class="button is-primary" :disabled="saving">
            {{ t('game.save') }}
          </button>
        </div>
        <label v-if="country" class="checkbox game-flag mt-3">
          <input v-model="flag" type="checkbox" />
          {{ t('game.flag') }}
          <CountryFlag :code="country" />
        </label>
        <p v-if="saveError" id="game-save-error" class="game-error mt-3" role="alert">
          {{ t(saveError) }}
        </p>
      </form>
      <p v-else-if="state === 'over' && !runId" class="mt-5">{{ t('game.offline') }}</p>
      <p v-if="saved" class="game-saved mt-5" role="status">
        {{
          saved.number > 1
            ? t('game.savedNumber', { name: `${saved.name} #${saved.number}`, rank: saved.rank })
            : t('game.saved', { rank: saved.rank })
        }}
      </p>

      <section class="mt-6" aria-labelledby="game-scores">
        <h2 id="game-scores" class="title is-3">{{ t('game.scores') }}</h2>
        <div v-if="scoresFailed" role="alert">
          <p>{{ t('game.scoresError') }}</p>
          <button type="button" class="button is-text mt-3" @click="loadScores">
            {{ t('common.retry') }}
          </button>
        </div>
        <p v-else-if="scores && !scores.length">{{ t('game.scoresEmpty') }}</p>
        <ol v-else-if="scores" class="game-scores">
          <li
            v-for="(entry, index) in scores"
            :key="`${entry.name}#${entry.number}`"
            :class="{ 'is-mine': isMine(entry) }"
          >
            <span class="game-rank" aria-hidden="true">{{ index + 1 }}</span>
            <span class="game-name">
              {{ entry.name }}
              <span v-if="entry.number > 1" class="game-number">#{{ entry.number }}</span>
              <CountryFlag v-if="entry.country" :code="entry.country" class="ml-2" />
            </span>
            <span>{{ number(entry.score) }}</span>
          </li>
        </ol>
      </section>
    </div>
  </main>
</template>

<style scoped>
.game-stage {
  --frame: var(--px-line, var(--site-border));
  position: relative;
  margin: var(--px, 0);
  box-shadow:
    0 calc(-1 * var(--px, 1px)) 0 0 var(--frame),
    0 var(--px, 1px) 0 0 var(--frame),
    calc(-1 * var(--px, 1px)) 0 0 0 var(--frame),
    var(--px, 1px) 0 0 0 var(--frame),
    calc(var(--px, 1px) * 2) calc(var(--px, 1px) * 2) 0 var(--px, 1px) var(--px-shadow, #0003);
  cursor: pointer;
  /* A tap jumps; it must not scroll, zoom or select. */
  touch-action: none;
  user-select: none;
  -webkit-user-select: none;
  -webkit-touch-callout: none;
}
.game-stage:focus-visible {
  outline: 3px solid var(--px-ember, var(--site-accent));
  outline-offset: calc(var(--px, 1px) + 4px);
}
.game-stage canvas {
  display: block;
  width: 100%;
  image-rendering: pixelated;
}
/* On the drawing, so the same colors in both themes. */
.game-score {
  position: absolute;
  top: 0.5rem;
  right: 0.75rem;
  display: flex;
  gap: 1.25rem;
  color: #fff;
  font-size: 1.25rem;
  font-variant-numeric: tabular-nums;
  text-shadow: 2px 2px 0 #0c0a1c;
}
.game-overlay {
  position: absolute;
  inset: 0;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 1rem;
}
.game-result {
  color: #fff;
  font-size: 1.75rem;
  font-weight: 700;
  text-shadow: 3px 3px 0 #0c0a1c;
}
.game-form {
  max-width: 30rem;
  margin-top: 2rem;
  padding: 1.25rem;
}
.game-form-row {
  display: flex;
  gap: 1rem;
}
.game-error {
  color: var(--px-berry, var(--site-accent));
}
.game-saved {
  color: var(--px-moss, var(--site-accent));
  font-size: 1.25rem;
}
.game-scores {
  max-width: 30rem;
  margin: 0;
  list-style: none;
}
.game-scores li {
  display: grid;
  grid-template-columns: 2.5rem 1fr auto;
  padding: 0.5rem 0.75rem;
  border-bottom: 2px solid var(--px-line, var(--site-border));
  font-variant-numeric: tabular-nums;
}
.game-scores .is-mine {
  background: var(--px-raised, var(--site-hover));
}
.game-rank {
  color: var(--px-ember, var(--site-accent));
}
.game-flag {
  display: inline-flex;
  align-items: center;
  gap: 0.6rem;
}
.game-number {
  opacity: 0.75;
}
.game-name {
  overflow-wrap: anywhere;
}
@media (max-width: 768px) {
  .game-page {
    padding-top: 1.5rem;
  }
}
</style>
