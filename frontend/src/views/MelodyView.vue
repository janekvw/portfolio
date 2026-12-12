<script setup>
import { computed, onMounted, onUnmounted, reactive, ref, watch } from 'vue'
import { useI18n } from 'vue-i18n'
import { useRoute } from 'vue-router'
import WolfSprite from '../components/WolfSprite.vue'
import { IconPlayerPlay, IconPlayerStop } from '../icons.js'
import {
  createMelody,
  decodeMelody,
  DRUMS,
  encodeMelody,
  firstMelody,
  isEmpty,
  MAX_TEMPO,
  MIN_TEMPO,
  NOTES,
  randomMelody,
  ROWS,
  STEPS,
  WAVES,
} from '../melody'
import { createPlayer, previewRow } from '../melody-player'
import { soundEnabled } from '../sound'

const DRAFT_KEY = 'melody-draft'
const { t } = useI18n({ useScope: 'global' })
const route = useRoute()
const grid = ref(null)
const linkField = ref(null)
const playing = ref(false)
// The step that sounds now, or null.
const now = ref(null)
const muted = ref(false)
const silent = ref(false)
const copied = ref(false)
const link = ref('')
const brokenLink = ref(false)
// The one cell that Tab reaches; arrow keys move from there.
const focused = ref({ row: 2, step: 0 })
const melody = reactive(load())
const player = createPlayer(() => melody, {
  onStep(step) {
    now.value = step
    muted.value = !soundEnabled()
  },
})

function load() {
  const shared = route.query.tune
  const melodyInLink = decodeMelody(shared)
  if (melodyInLink) return melodyInLink
  brokenLink.value = shared !== undefined
  try {
    return decodeMelody(localStorage.getItem(DRAFT_KEY)) ?? firstMelody()
  } catch {
    return firstMelody()
  }
}

// The address always holds the melody on screen, so reloading or bookmarking keeps it.
watch(melody, () => {
  const text = encodeMelody(melody)
  copied.value = false
  link.value = ''
  brokenLink.value = false
  const url = new URL(window.location.href)
  url.searchParams.set('tune', text)
  window.history.replaceState(window.history.state, '', url)
  try {
    localStorage.setItem(DRAFT_KEY, text)
  } catch {
    // Without storage the link still holds the melody.
  }
})

const rowName = (row) =>
  row < NOTES.length ? NOTES[row].name : t(`melody.drums.${DRUMS[row - NOTES.length]}`)
const cellName = (row, step) => t('melody.cell', { row: rowName(row), step: step + 1 })

function play() {
  silent.value = !player.start()
  playing.value = !silent.value
  muted.value = !soundEnabled()
}
function stop() {
  player.stop()
  playing.value = false
  now.value = null
}
function replace(next) {
  Object.assign(melody, next)
}

function set(row, step, on) {
  if (melody.cells[row][step] === on) return
  melody.cells[row][step] = on
  if (on && !playing.value) previewRow(row, melody.wave)
}
// Pressing a cell flips it; dragging on gives every cell on the way the same state.
let painting = null
function cellOf(target) {
  const cell = target?.closest?.('[data-row]')
  return cell ? { row: Number(cell.dataset.row), step: Number(cell.dataset.step) } : null
}
function startPainting(event) {
  const cell = cellOf(event.target)
  if (!cell || event.button) return
  // A finger otherwise stays tied to the cell it touched first.
  if (event.target.hasPointerCapture?.(event.pointerId))
    event.target.releasePointerCapture(event.pointerId)
  painting = !melody.cells[cell.row][cell.step]
  focused.value = cell
  set(cell.row, cell.step, painting)
}
function paintOn(event) {
  if (painting === null) return
  const cell = cellOf(document.elementFromPoint(event.clientX, event.clientY))
  if (cell) set(cell.row, cell.step, painting)
}
function stopPainting() {
  painting = null
}
// Space and Enter click without a pointer; a pointer was handled when it went down.
function onClick(event) {
  const cell = cellOf(event.target)
  if (cell && event.detail === 0) set(cell.row, cell.step, !melody.cells[cell.row][cell.step])
}
const moves = { ArrowLeft: [0, -1], ArrowRight: [0, 1], ArrowUp: [-1, 0], ArrowDown: [1, 0] }
function onKey(event) {
  const move = moves[event.key]
  if (!move) return
  event.preventDefault()
  const { row, step } = focused.value
  focused.value = {
    row: Math.min(ROWS - 1, Math.max(0, row + move[0])),
    step: (step + move[1] + STEPS) % STEPS,
  }
  grid.value
    .querySelector(`[data-row="${focused.value.row}"][data-step="${focused.value.step}"]`)
    .focus()
}

async function share() {
  const url = new URL(window.location.href)
  url.searchParams.set('tune', encodeMelody(melody))
  url.hash = ''
  try {
    await navigator.clipboard.writeText(url.href)
    copied.value = true
  } catch {
    // Copying may be blocked; then the visitor can copy the link by hand.
    link.value = url.href
    requestAnimationFrame(() => linkField.value?.select())
  }
}

// The wolf dances: it steps on every beat, turns around every four, jumps on a kick and
// sings on a note.
const beat = computed(() => (now.value === null ? null : Math.floor(now.value / 2)))
const sounds = (row) => now.value !== null && melody.cells[row][now.value]
const jumping = computed(() => sounds(ROWS - 1))
const singing = computed(() => now.value !== null && NOTES.some((_, row) => sounds(row)))
const frame = computed(() => {
  if (now.value === null) return 'sit'
  if (singing.value && now.value % 2 === 0) return 'woof'
  return beat.value % 2 ? 'walk1' : 'walk2'
})

function onVisibility() {
  // Browsers slow timers in a hidden tab, and the music would stutter.
  if (document.hidden) stop()
}
onMounted(() => {
  window.addEventListener('pointerup', stopPainting)
  window.addEventListener('pointercancel', stopPainting)
  document.addEventListener('visibilitychange', onVisibility)
})
onUnmounted(() => {
  player.stop()
  window.removeEventListener('pointerup', stopPainting)
  window.removeEventListener('pointercancel', stopPainting)
  document.removeEventListener('visibilitychange', onVisibility)
})
</script>

<template>
  <main class="section melody-page">
    <div class="container is-max-desktop">
      <h1 class="title is-1">{{ t('melody.heading') }}</h1>
      <p class="is-size-5 mb-5">{{ t('melody.description') }}</p>
      <p v-if="brokenLink" class="mb-4" role="alert">{{ t('melody.brokenLink') }}</p>

      <div class="melody-stage">
        <div class="melody-floor" :class="{ 'is-on': playing }" aria-hidden="true">
          <span
            v-for="tile in 8"
            :key="tile"
            class="melody-tile"
            :class="{ 'is-lit': beat !== null && (tile + beat) % 2 === 0 }"
            :style="{ '--tile': `var(--row-${(tile + (beat ?? 0)) % 8})` }"
          ></span>
          <WolfSprite
            class="melody-wolf"
            :class="{ 'is-jumping': jumping, 'is-mirrored': beat !== null && beat >= 4 }"
            :frame="frame"
          />
        </div>
        <button
          type="button"
          class="button is-primary melody-play"
          data-sound="none"
          @click="playing ? stop() : play()"
        >
          <component
            :is="playing ? IconPlayerStop : IconPlayerPlay"
            :size="20"
            class="mr-2"
            aria-hidden="true"
          />{{ t(playing ? 'melody.stop' : 'melody.play') }}
        </button>
      </div>

      <div
        ref="grid"
        class="melody-grid"
        role="group"
        :aria-label="t('melody.grid')"
        aria-describedby="melody-keys"
        @pointerdown="startPainting"
        @pointermove="paintOn"
        @click="onClick"
        @keydown="onKey"
      >
        <div
          v-for="(cells, row) in melody.cells"
          :key="row"
          class="melody-row"
          :class="{ 'is-first-drum': row === NOTES.length }"
          :style="{ '--row': `var(--row-${row})` }"
        >
          <span class="melody-label" aria-hidden="true">{{ rowName(row) }}</span>
          <button
            v-for="(on, step) in cells"
            :key="step"
            type="button"
            class="melody-cell"
            :class="{ 'is-on': on, 'is-now': step === now, 'is-beat': step % 4 === 0 }"
            data-sound="none"
            :data-row="row"
            :data-step="step"
            :tabindex="focused.row === row && focused.step === step ? 0 : -1"
            :aria-pressed="on"
            :aria-label="cellName(row, step)"
          ></button>
        </div>
      </div>
      <p id="melody-keys" class="is-sr-only">{{ t('melody.keys') }}</p>

      <div class="melody-controls">
        <button type="button" class="button" data-sound="none" @click="replace(randomMelody())">
          {{ t('melody.surprise') }}
        </button>
        <button
          type="button"
          class="button"
          :disabled="isEmpty(melody)"
          @click="melody.cells = createMelody().cells"
        >
          {{ t('melody.clear') }}
        </button>
        <button type="button" class="button" :disabled="isEmpty(melody)" @click="share">
          {{ t('melody.share') }}
        </button>
      </div>
      <div class="melody-settings">
        <div>
          <label for="melody-tempo">{{ t('melody.tempo', { tempo: melody.tempo }) }}</label>
          <input
            id="melody-tempo"
            v-model.number="melody.tempo"
            type="range"
            :min="MIN_TEMPO"
            :max="MAX_TEMPO"
            step="5"
          />
        </div>
        <div>
          <label for="melody-wave">{{ t('melody.wave') }}</label>
          <div class="select">
            <select id="melody-wave" v-model="melody.wave">
              <option v-for="wave in WAVES" :key="wave" :value="wave">
                {{ t(`melody.waves.${wave}`) }}
              </option>
            </select>
          </div>
        </div>
      </div>
      <div class="melody-messages" aria-live="polite">
        <p v-if="silent">{{ t('melody.noAudio') }}</p>
        <p v-else-if="playing && muted">{{ t('melody.muted') }}</p>
        <p v-if="copied" class="melody-copied">{{ t('melody.copied') }}</p>
        <div v-if="link">
          <label for="melody-link">{{ t('melody.copyThis') }}</label>
          <input id="melody-link" ref="linkField" class="input" readonly :value="link" />
        </div>
      </div>
    </div>
  </main>
</template>

<style scoped>
.melody-page {
  --row-0: #e0607e;
  --row-1: #e8871e;
  --row-2: #f4c542;
  --row-3: #6cc177;
  --row-4: #3fa7a0;
  --row-5: #4f8fd8;
  --row-6: #7d72e0;
  --row-7: #b868c8;
  --row-8: #cfc9e6;
  --row-9: #ecca9c;
  --row-10: #b9794a;
}
/* A dance floor with its own colors in both themes. */
.melody-stage {
  position: relative;
}
/* On the floor, so the wolf is in view when it starts to dance. */
.melody-play {
  position: absolute;
  top: 1rem;
  left: 1rem;
}
.melody-floor {
  position: relative;
  display: grid;
  grid-template-columns: repeat(8, 1fr);
  align-items: end;
  height: 132px;
  margin-bottom: 1.5rem;
  background: #16122e;
  box-shadow: 0 0 0 4px #0c0a1c;
}
.melody-tile {
  height: 24px;
  background: #30285e;
  box-shadow: inset 0 0 0 2px #0c0a1c;
}
.melody-tile.is-lit {
  background: var(--tile);
}
.melody-wolf {
  position: absolute;
  bottom: 14px;
  left: 50%;
  width: 96px;
  height: 96px;
  margin-left: -48px;
}
.melody-wolf.is-mirrored {
  transform: scaleX(-1);
}
.melody-wolf.is-jumping {
  translate: 0 -12px;
}
.melody-grid {
  display: grid;
  gap: 4px;
  /* Dragging draws here instead of scrolling. */
  touch-action: none;
  user-select: none;
  -webkit-user-select: none;
}
.melody-row {
  display: grid;
  grid-template-columns: 5.5rem repeat(16, minmax(0, 1fr));
  gap: 4px;
}
.melody-row.is-first-drum {
  margin-top: 10px;
}
.melody-label {
  align-self: center;
  overflow: hidden;
  color: var(--px-muted, var(--site-muted));
  font-size: 0.95rem;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.melody-cell {
  height: 28px;
  padding: 0;
  border: 0;
  border-radius: 0;
  background: var(--px-panel, var(--site-surface));
  box-shadow: inset 0 0 0 2px var(--px-line, var(--site-border));
  cursor: pointer;
}
.melody-cell.is-beat {
  background: var(--px-raised, var(--site-hover));
}
.melody-cell.is-on {
  background: var(--row);
  box-shadow:
    inset 0 0 0 2px #0c0a1c,
    inset 0 5px 0 0 #ffffff66;
}
.melody-cell.is-now {
  box-shadow: inset 0 0 0 3px var(--px-ember, var(--site-accent));
}
.melody-cell.is-on.is-now {
  background: #fff;
  box-shadow: inset 0 0 0 5px var(--row);
}
.is-retro .melody-cell:focus-visible {
  position: relative;
  z-index: 1;
  outline: 3px solid var(--px-text);
  outline-offset: 1px;
}
.melody-controls {
  display: flex;
  flex-wrap: wrap;
  gap: 1rem;
  margin-top: 2rem;
}
.melody-settings {
  display: flex;
  flex-wrap: wrap;
  gap: 1rem 2.5rem;
  align-items: end;
  margin-top: 1.5rem;
}
.melody-settings label {
  display: block;
  margin-bottom: 0.5rem;
}
.melody-settings input {
  width: 14rem;
  max-width: 100%;
  accent-color: var(--px-ember, var(--site-accent));
}
.melody-messages {
  min-height: 3rem;
  margin-top: 1.25rem;
}
.melody-copied {
  color: var(--px-moss, var(--site-accent));
}
@media (max-width: 768px) {
  .melody-page {
    padding-top: 1.5rem;
  }
  .melody-grid,
  .melody-row {
    gap: 2px;
  }
  .melody-row {
    grid-template-columns: repeat(16, minmax(0, 1fr));
  }
  .melody-label {
    display: none;
  }
  .melody-floor {
    height: 108px;
  }
  .melody-wolf {
    /* Beside the play button. */
    left: 74%;
    width: 72px;
    height: 72px;
    margin-left: -36px;
  }
}
@media (prefers-reduced-motion: reduce) {
  .melody-wolf.is-jumping {
    translate: none;
  }
}
</style>
