<script setup>
import { computed, nextTick, onMounted, onUnmounted, ref, shallowRef } from 'vue'
import { useI18n } from 'vue-i18n'
import {
  cellAt,
  clock,
  createPicture,
  createReplay,
  paint,
  PALETTE,
  replayDuration,
  SIZE,
} from '../canvas-state'
import { IconHistory, IconPlayerPause, IconPlayerPlay, IconZoomIn, IconZoomOut } from '../icons.js'
import { playSound } from '../sound'
import { visitorId } from '../visitor-id'

// The canvas all visitors draw on together. Choosing a cell is free; placing a pixel
// starts a minute's wait, so a stray tap on a phone does not cost a turn.
const { t } = useI18n({ useScope: 'global' })
const picture = createPicture()
const board = ref(null)
const scroller = ref(null)
const color = ref(0)
const cell = ref(null)
const zoomed = ref(false)
const loadFailed = ref(false)
const loaded = ref(false)
const placing = ref(false)
const message = ref('')
const error = ref('')
// Short rings around pixels other visitors just placed.
const pings = ref([])
const now = ref(Date.now())
const waitUntil = ref(0)
// The film of the drawing. While it is open, live pixels only go into `picture`.
const replay = shallowRef(null)
const shown = ref(0)
const playing = ref(false)
const startingReplay = ref(false)
const replayButton = ref(null)
const playButton = ref(null)
let frame
let gone = false
let visitor
let stream
let ticker
let latestLoad = 0

const wait = computed(() => Math.max(0, Math.ceil((waitUntil.value - now.value) / 1000)))
const colorName = (value) => t(`canvas.colors.${PALETTE[value].name}`)
const position = ({ x, y }) => ({ left: `${(x / SIZE) * 100}%`, top: `${(y / SIZE) * 100}%` })

function startWait(seconds) {
  now.value = Date.now()
  waitUntil.value = now.value + seconds * 1000
}

function draw(x, y) {
  const context = replay.value ? null : board.value?.getContext('2d')
  if (!context) return
  const value = picture.colorAt(x, y)
  // An empty cell shows the paper behind the canvas.
  context.clearRect(x, y, 1, 1)
  if (value === null) return
  context.fillStyle = PALETTE[value].hex
  context.fillRect(x, y, 1, 1)
}
function drawAll() {
  if (!replay.value) paint(board.value, picture.colorAt)
}

async function load() {
  const current = ++latestLoad
  picture.beginLoad()
  try {
    const response = await fetch('/api/canvas', {
      cache: 'no-store',
      headers: { 'Canvas-Visitor': visitor },
    })
    if (!response.ok) throw new Error(`Canvas failed with ${response.status}`)
    const body = await response.json()
    if (current !== latestLoad) return
    picture.load(body.cells)
    startWait(body.waitSeconds)
    loaded.value = true
    loadFailed.value = false
    drawAll()
  } catch {
    // A failed catch-up keeps the picture that is already on screen.
    if (current === latestLoad) loadFailed.value = !loaded.value
  }
}

function listen() {
  if (typeof EventSource === 'undefined') return
  stream = new EventSource('/api/canvas/stream')
  // Every time it (re)connects, catch up on pixels placed while it was not listening.
  stream.addEventListener('open', load)
  // The owner took pixels away, or brought them back.
  stream.addEventListener('redraw', load)
  stream.addEventListener('pixel', (event) => {
    const pixel = JSON.parse(event.data)
    if (!picture.apply(pixel)) return
    if (replay.value) return
    draw(pixel.x, pixel.y)
    const ping = { id: pixel.id, ...position(pixel) }
    pings.value = [...pings.value, ping].slice(-12)
    setTimeout(() => (pings.value = pings.value.filter((item) => item !== ping)), 1200)
  })
}

function select(next) {
  cell.value = next
  message.value = ''
  error.value = ''
}
function pick(event) {
  if (replay.value) return
  const next = cellAt(event.clientX, event.clientY, board.value.getBoundingClientRect())
  // A second click on the chosen cell places the pixel.
  if (cell.value && cell.value.x === next.x && cell.value.y === next.y) return place()
  select(next)
}
const moves = { ArrowLeft: [-1, 0], ArrowRight: [1, 0], ArrowUp: [0, -1], ArrowDown: [0, 1] }
function onKey(event) {
  if (replay.value) return
  if (event.key === 'Enter' || event.key === ' ') {
    event.preventDefault()
    if (cell.value) place()
    return
  }
  const move = moves[event.key]
  if (!move) return
  event.preventDefault()
  const inside = (value) => Math.min(SIZE - 1, Math.max(0, value))
  const from = cell.value
  select(
    from
      ? { x: inside(from.x + move[0]), y: inside(from.y + move[1]) }
      : { x: SIZE / 2, y: SIZE / 2 },
  )
  nextTick(keepCellInView)
}
function keepCellInView() {
  const box = scroller.value
  if (!zoomed.value || !cell.value) return
  const scale = board.value.clientWidth / SIZE
  box.scrollLeft = (cell.value.x + 0.5) * scale - box.clientWidth / 2
  box.scrollTop = (cell.value.y + 0.5) * scale - box.clientHeight / 2
}
async function toggleZoom() {
  zoomed.value = !zoomed.value
  await nextTick()
  keepCellInView()
}

async function place() {
  if (!cell.value || placing.value || wait.value || !loaded.value) return
  const pixel = { ...cell.value, color: color.value }
  placing.value = true
  message.value = ''
  error.value = ''
  try {
    const response = await fetch('/api/canvas/pixels', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ visitor, ...pixel }),
      signal: AbortSignal.timeout(15000),
    })
    if (response.status === 429) {
      startWait((await response.json()).waitSeconds)
      error.value = 'canvas.tooSoon'
      return
    }
    if (!response.ok) throw new Error(`Placing failed with ${response.status}`)
    const placed = await response.json()
    // The live event of this pixel may have been first; applying it twice is harmless.
    picture.apply({ id: placed.id, ...pixel })
    draw(pixel.x, pixel.y)
    startWait(placed.waitSeconds)
    message.value = 'canvas.placed'
    playSound('confirm')
  } catch {
    error.value = 'canvas.error'
  } finally {
    placing.value = false
  }
}

async function openReplay() {
  startingReplay.value = true
  message.value = ''
  error.value = ''
  try {
    const response = await fetch('/api/canvas/history', {
      cache: 'no-store',
      signal: AbortSignal.timeout(15000),
    })
    if (!response.ok) throw new Error(`Replay failed with ${response.status}`)
    const history = await response.json()
    if (gone) return
    if (!history.steps.length) {
      message.value = 'canvas.replayEmpty'
      return
    }
    pings.value = []
    replay.value = createReplay(history)
    play()
    await nextTick()
    playButton.value?.focus()
  } catch {
    error.value = 'canvas.replayError'
  } finally {
    startingReplay.value = false
  }
}
function show(count) {
  shown.value = count
  replay.value.seek(count)
  paint(board.value, replay.value.colorAt)
}
function play() {
  const { total } = replay.value
  // At the end, playing starts over.
  const from = shown.value >= total ? 0 : shown.value
  const started = performance.now()
  playing.value = true
  show(from)
  const step = () => {
    const passed = (performance.now() - started) / replayDuration(total)
    const count = Math.min(total, from + Math.floor(passed * total))
    if (count !== shown.value) show(count)
    if (count >= total) playing.value = false
    else frame = requestAnimationFrame(step)
  }
  frame = requestAnimationFrame(step)
}
function pause() {
  cancelAnimationFrame(frame)
  playing.value = false
}
function scrub(event) {
  pause()
  show(Number(event.target.value))
}
async function closeReplay() {
  pause()
  replay.value = null
  shown.value = 0
  drawAll()
  await nextTick()
  replayButton.value?.focus()
}

onMounted(() => {
  visitor = visitorId('canvas-visitor')
  load()
  listen()
  ticker = setInterval(() => (now.value = Date.now()), 250)
})
onUnmounted(() => {
  gone = true
  latestLoad++
  cancelAnimationFrame(frame)
  stream?.close()
  clearInterval(ticker)
})
</script>

<template>
  <main class="section canvas-page">
    <div class="container is-max-desktop">
      <h1 class="title is-1">{{ t('canvas.heading') }}</h1>
      <p class="is-size-5 mb-5">{{ t('canvas.description') }}</p>
      <div v-if="loadFailed" class="notification is-danger is-light" role="alert">
        <p>{{ t('canvas.loadError') }}</p>
        <button type="button" class="button is-text mt-3" @click="load">
          {{ t('common.retry') }}
        </button>
      </div>
      <div class="canvas-layout">
        <div class="canvas-frame">
          <div ref="scroller" class="canvas-scroller">
            <div class="canvas-paper" :class="{ 'is-zoomed': zoomed }">
              <canvas
                ref="board"
                class="canvas-board"
                :width="SIZE"
                :height="SIZE"
                tabindex="0"
                role="application"
                :aria-label="t('canvas.label')"
                aria-describedby="canvas-keys"
                @click="pick"
                @keydown="onKey"
              ></canvas>
              <span v-if="zoomed" class="canvas-grid" aria-hidden="true"></span>
              <span
                v-for="ping in pings"
                :key="ping.id"
                class="canvas-ping"
                :style="{ left: ping.left, top: ping.top }"
                aria-hidden="true"
              ></span>
              <span
                v-if="cell && !replay"
                class="canvas-cursor"
                :style="{ ...position(cell), background: PALETTE[color].hex }"
                aria-hidden="true"
              ></span>
            </div>
          </div>
        </div>
        <div class="canvas-tools">
          <template v-if="!replay">
            <div class="canvas-palette" role="radiogroup" :aria-label="t('canvas.palette')">
              <label
                v-for="(option, value) in PALETTE"
                :key="option.name"
                class="canvas-swatch"
                :style="{ background: option.hex }"
                :title="colorName(value)"
              >
                <input
                  v-model="color"
                  type="radio"
                  name="canvas-color"
                  :value="value"
                  :aria-label="colorName(value)"
                />
              </label>
            </div>
            <div class="canvas-actions">
              <button
                type="button"
                class="button is-primary"
                data-sound="none"
                :disabled="!cell || !loaded || placing || wait > 0"
                @click="place"
              >
                <template v-if="wait">{{ t('canvas.wait', { time: clock(wait) }) }}</template>
                <template v-else>{{ t(cell ? 'canvas.place' : 'canvas.choose') }}</template>
              </button>
              <button type="button" class="button" :aria-pressed="zoomed" @click="toggleZoom">
                <component :is="zoomed ? IconZoomOut : IconZoomIn" :size="20" aria-hidden="true" />
                <span class="canvas-zoom-label">{{
                  t(zoomed ? 'canvas.zoomOut' : 'canvas.zoomIn')
                }}</span>
              </button>
              <button
                ref="replayButton"
                type="button"
                class="button"
                :disabled="!loaded || startingReplay"
                @click="openReplay"
              >
                <IconHistory :size="20" aria-hidden="true" />
                <span class="canvas-zoom-label">{{ t('canvas.replay') }}</span>
              </button>
            </div>
          </template>
          <div v-else class="canvas-replay" role="group" :aria-label="t('canvas.replay')">
            <label for="canvas-moment">{{
              t('canvas.moment', { shown, total: replay.total })
            }}</label>
            <input
              id="canvas-moment"
              type="range"
              min="0"
              :max="replay.total"
              :value="shown"
              @input="scrub"
            />
            <div class="canvas-replay-actions">
              <button
                ref="playButton"
                type="button"
                class="button is-primary"
                @click="playing ? pause() : play()"
              >
                <component
                  :is="playing ? IconPlayerPause : IconPlayerPlay"
                  :size="20"
                  class="mr-2"
                  aria-hidden="true"
                />{{ t(playing ? 'canvas.pause' : 'canvas.play') }}
              </button>
              <button type="button" class="button" @click="closeReplay">
                {{ t('canvas.closeReplay') }}
              </button>
            </div>
          </div>
          <p class="canvas-result" aria-live="polite">
            <span v-if="error" class="is-error">{{ t(error) }}</span>
            <span v-else-if="message">{{ t(message) }}</span>
          </p>
          <p id="canvas-keys" class="is-sr-only">{{ t('canvas.keys') }}</p>
          <p class="is-sr-only" aria-live="polite">
            <template v-if="cell">{{
              t('canvas.cell', { column: cell.x + 1, row: cell.y + 1 })
            }}</template>
          </p>
        </div>
      </div>
    </div>
  </main>
</template>

<style scoped>
.canvas-layout {
  display: grid;
  gap: 1.75rem;
}
.canvas-frame {
  --frame: var(--px-line, var(--site-border));
  max-width: 640px;
  min-width: 0;
  margin: var(--px, 0);
  box-shadow:
    0 calc(-1 * var(--px, 1px)) 0 0 var(--frame),
    0 var(--px, 1px) 0 0 var(--frame),
    calc(-1 * var(--px, 1px)) 0 0 0 var(--frame),
    var(--px, 1px) 0 0 0 var(--frame),
    calc(var(--px, 1px) * 2) calc(var(--px, 1px) * 2) 0 var(--px, 1px) var(--px-shadow, #0003);
}
/* Zooming enlarges the drawing inside this square, which then scrolls. */
.canvas-scroller {
  aspect-ratio: 1;
  overflow: auto;
}
.canvas-paper {
  position: relative;
  width: 100%;
  aspect-ratio: 1;
  /* The same paper in both themes, so everyone sees the same drawing. */
  background: #e9e4f7;
}
.canvas-paper.is-zoomed {
  width: 300%;
}
.canvas-board {
  display: block;
  width: 100%;
  height: 100%;
  image-rendering: pixelated;
  cursor: crosshair;
  touch-action: manipulation;
}
.canvas-board:focus-visible {
  outline: 4px solid var(--px-ember, var(--site-accent));
  outline-offset: -4px;
}
.canvas-grid {
  position: absolute;
  inset: 0;
  background-image:
    linear-gradient(to right, #1b164052 1px, transparent 1px),
    linear-gradient(to bottom, #1b164052 1px, transparent 1px);
  background-size: calc(100% / 64) calc(100% / 64);
  pointer-events: none;
}
/* The chosen cell previews its color, with a light and a dark ring so it stands out on
   every drawing. */
.canvas-cursor,
.canvas-ping {
  position: absolute;
  width: calc(100% / 64);
  aspect-ratio: 1;
  pointer-events: none;
}
.canvas-cursor {
  box-shadow:
    0 0 0 2px #fff,
    0 0 0 4px #1b1640;
}
.canvas-ping {
  box-shadow: 0 0 0 3px #e8871e;
  animation: canvas-ping 1.2s steps(6) forwards;
}
@keyframes canvas-ping {
  to {
    opacity: 0;
    box-shadow: 0 0 0 14px #e8871e;
  }
}
.canvas-tools {
  display: grid;
  align-content: start;
  gap: 1rem;
  max-width: 640px;
}
.canvas-palette {
  display: grid;
  grid-template-columns: repeat(8, minmax(0, 1fr));
  gap: 0.5rem;
}
.canvas-swatch {
  position: relative;
  aspect-ratio: 1;
  box-shadow: 0 0 0 2px var(--px-line, var(--site-border));
  cursor: pointer;
}
.canvas-swatch input {
  position: absolute;
  inset: 0;
  width: 100%;
  height: 100%;
  margin: 0;
  opacity: 0;
  cursor: pointer;
}
.canvas-swatch:has(input:checked) {
  box-shadow:
    0 0 0 2px var(--px-panel, var(--site-surface)),
    0 0 0 6px var(--px-ember, var(--site-accent));
}
.canvas-swatch:has(input:focus-visible) {
  outline: 3px solid var(--px-text, var(--site-text));
  outline-offset: 7px;
}
.canvas-actions {
  display: grid;
  gap: 1rem;
}
.canvas-replay {
  display: grid;
  gap: 1rem;
}
.canvas-replay input {
  width: 100%;
  accent-color: var(--px-ember, var(--site-accent));
}
.canvas-replay-actions {
  display: flex;
  flex-wrap: wrap;
  gap: 0.75rem;
}
.canvas-zoom-label {
  margin-left: 0.5rem;
}
.canvas-result {
  min-height: 1.5em;
  color: var(--px-moss, var(--site-accent));
}
.canvas-result .is-error {
  color: var(--px-berry, var(--site-accent));
}
/* On a phone the canvas, the colors and the button fit above the floating HUD. */
@media (max-width: 768px) {
  .canvas-page {
    padding-top: 1.5rem;
  }
  .canvas-layout {
    gap: 1.25rem;
  }
  .canvas-tools {
    position: relative;
    gap: 0.75rem;
  }
  /* Below the buttons the HUD would hide it, so a message covers the canvas edge. */
  .canvas-result {
    position: absolute;
    right: 0;
    bottom: calc(100% + 1.75rem);
    left: 0;
    min-height: 0;
    pointer-events: none;
    text-align: center;
  }
  .canvas-result span {
    display: inline-block;
    padding: 0.25rem 0.75rem;
    background: var(--px-panel, var(--site-surface));
    box-shadow: 0 0 0 2px var(--px-line, var(--site-border));
  }
  .canvas-actions {
    grid-template-columns: minmax(0, 1fr) auto auto;
  }
  .canvas-zoom-label {
    position: absolute;
    width: 1px;
    height: 1px;
    overflow: hidden;
    clip-path: inset(50%);
  }
}
@media (min-width: 1024px) {
  /* The whole canvas stays in view on a lower screen. */
  .canvas-layout {
    --canvas: clamp(400px, calc(100svh - 340px), 640px);
    grid-template-columns: var(--canvas) minmax(0, 18rem);
    gap: 2.5rem;
  }
  .canvas-palette {
    grid-template-columns: repeat(4, minmax(0, 1fr));
    gap: 0.75rem;
  }
}
@media (prefers-reduced-motion: reduce) {
  .canvas-ping {
    animation: none;
  }
}
</style>
