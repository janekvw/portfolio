<script setup>
import { computed, onMounted, ref, shallowRef } from 'vue'
import { useI18n } from 'vue-i18n'
import { adminErrorKey, adminRequest } from '../admin-api'
import { cellAt, createReplay, paint, PALETTE, SIZE } from '../canvas-state'

const { t, locale } = useI18n({ useScope: 'global' })
const board = ref(null)
const replay = shallowRef(null)
const steps = shallowRef([])
const shown = ref(0)
const cell = ref(null)
const cellPixels = ref(null)
const reverts = ref([])
const busy = ref(false)
const error = ref('')
const notice = ref('')
const dateFormat = computed(
  () => new Intl.DateTimeFormat(locale.value, { dateStyle: 'medium', timeStyle: 'medium' }),
)
const date = (value) => dateFormat.value.format(new Date(value))
const isPast = computed(() => shown.value < steps.value.length)

function show(count) {
  shown.value = count
  replay.value.seek(count)
  paint(board.value, replay.value.colorAt)
}

async function load() {
  const [history, list] = await Promise.all([
    adminRequest('canvas/history'),
    adminRequest('canvas/reverts'),
  ])
  steps.value = history.steps
  reverts.value = list
  replay.value = createReplay({
    start: history.start,
    steps: history.steps.map(({ x, y, color }) => (y * SIZE + x) * 16 + color),
  })
  show(history.steps.length)
  if (cell.value) await loadCell()
}
async function loadCell() {
  cellPixels.value = await adminRequest(`canvas/cells/${cell.value.x}/${cell.value.y}`)
}
// One request at a time, so an older answer never replaces a newer one.
async function run(action) {
  busy.value = true
  error.value = ''
  notice.value = ''
  try {
    await action()
  } catch (failure) {
    error.value = adminErrorKey(failure)
  } finally {
    busy.value = false
  }
}
async function change(path, options) {
  await adminRequest(`canvas/reverts/${path}`, options)
  notice.value = 'canvas.admin.changed'
  await load()
}
const revert = (kind, pixelId) =>
  run(() =>
    change(kind, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ pixelId }),
    }),
  )

function pick(event) {
  if (busy.value) return
  cell.value = cellAt(event.clientX, event.clientY, board.value.getBoundingClientRect())
  cellPixels.value = null
  run(loadCell)
}
function revertVisitor(pixel) {
  const values = { code: pixel.visitor, count: pixel.visitorPixels }
  if (window.confirm(t('canvas.admin.confirmVisitor', values))) revert('visitor', pixel.id)
}
function restore() {
  const count = steps.value.length - shown.value
  if (!window.confirm(t('canvas.admin.confirmRestore', { count }))) return
  // Before the first step, everything from that step on goes.
  revert('moment', shown.value ? steps.value[shown.value - 1].id : steps.value[0].id - 1)
}
const undo = (entry) => run(() => change(entry.id, { method: 'DELETE' }))

onMounted(() => run(load))
</script>

<template>
  <main class="section">
    <div class="container is-max-desktop">
      <h1 class="title is-2">{{ t('canvas.name') }}</h1>
      <p class="mb-5">{{ t('canvas.admin.description') }}</p>
      <p v-if="notice" role="status" class="notification is-success is-light">{{ t(notice) }}</p>
      <p v-if="error" role="alert" class="notification is-danger is-light">{{ t(error) }}</p>
      <p v-if="busy && !replay" role="status">{{ t('canvas.admin.loading') }}</p>
      <div v-show="replay" class="columns">
        <div class="column is-7">
          <div class="admin-canvas">
            <canvas
              ref="board"
              :width="SIZE"
              :height="SIZE"
              role="img"
              :aria-label="t('canvas.label')"
              @click="pick"
            ></canvas>
            <span
              v-if="cell"
              class="admin-canvas-cursor"
              :style="{ left: `${(cell.x / SIZE) * 100}%`, top: `${(cell.y / SIZE) * 100}%` }"
              aria-hidden="true"
            ></span>
          </div>
          <div v-if="steps.length" class="mt-4">
            <label class="label" for="admin-canvas-moment">{{ t('canvas.admin.moment') }}</label>
            <input
              id="admin-canvas-moment"
              class="admin-canvas-range"
              type="range"
              min="0"
              :max="steps.length"
              :value="shown"
              :disabled="busy"
              @input="show(Number($event.target.value))"
            />
            <p class="mb-3">
              {{ t('canvas.moment', { shown, total: steps.length })
              }}<template v-if="shown">, {{ date(steps[shown - 1].placedAt) }}</template>
            </p>
            <button
              type="button"
              class="button is-danger is-outlined"
              :disabled="busy || !isPast"
              @click="restore"
            >
              {{ t('canvas.admin.restore') }}
            </button>
          </div>
          <p v-else class="mt-4">{{ t('canvas.replayEmpty') }}</p>
        </div>
        <div class="column">
          <section v-if="cell" class="mb-5" aria-live="polite">
            <h2 class="title is-5">
              {{ t('canvas.cell', { column: cell.x + 1, row: cell.y + 1 }) }}
            </h2>
            <p v-if="cellPixels && !cellPixels.length">{{ t('canvas.admin.cellEmpty') }}</p>
            <ul v-else-if="cellPixels">
              <li v-for="pixel in cellPixels" :key="pixel.id" class="box">
                <p>
                  <span
                    class="admin-canvas-color"
                    :style="{ background: PALETTE[pixel.color].hex }"
                    :title="t(`canvas.colors.${PALETTE[pixel.color].name}`)"
                  ></span>
                  <strong>{{ t('canvas.admin.visitor', { code: pixel.visitor }) }}</strong>
                </p>
                <p>{{ date(pixel.placedAt) }}</p>
                <p class="mb-3">{{ t('canvas.admin.visitorPixels', pixel.visitorPixels) }}</p>
                <span v-if="pixel.reverted" class="tag">{{ t('canvas.admin.reverted') }}</span>
                <button
                  v-else
                  type="button"
                  class="button is-small is-danger is-outlined"
                  :disabled="busy"
                  @click="revertVisitor(pixel)"
                >
                  {{ t('canvas.admin.revertVisitor') }}
                </button>
              </li>
            </ul>
          </section>
          <section>
            <h2 class="title is-5">{{ t('canvas.admin.history') }}</h2>
            <p v-if="!reverts.length">{{ t('canvas.admin.historyEmpty') }}</p>
            <ul v-else>
              <li v-for="entry in reverts" :key="entry.id" class="box">
                <p>
                  <strong>{{
                    entry.visitor
                      ? t('canvas.admin.visitor', { code: entry.visitor })
                      : t('canvas.admin.everyone')
                  }}</strong>
                </p>
                <p>{{ t('canvas.admin.pixels', entry.pixels) }}</p>
                <p class="mb-3">{{ date(entry.createdAt) }}</p>
                <span v-if="entry.undoneAt" class="tag">{{ t('canvas.admin.undone') }}</span>
                <button
                  v-else
                  type="button"
                  class="button is-small"
                  :disabled="busy"
                  @click="undo(entry)"
                >
                  {{ t('canvas.admin.undo') }}
                </button>
              </li>
            </ul>
          </section>
        </div>
      </div>
    </div>
  </main>
</template>

<style scoped>
.admin-canvas {
  position: relative;
  aspect-ratio: 1;
  background: #e9e4f7;
  border: 1px solid #b9b4cf;
}
.admin-canvas canvas {
  display: block;
  width: 100%;
  height: 100%;
  image-rendering: pixelated;
  cursor: crosshair;
}
.admin-canvas-cursor {
  position: absolute;
  width: calc(100% / 64);
  aspect-ratio: 1;
  box-shadow:
    0 0 0 2px #fff,
    0 0 0 4px #1b1640;
  pointer-events: none;
}
.admin-canvas-range {
  width: 100%;
}
.admin-canvas-color {
  display: inline-block;
  width: 1em;
  height: 1em;
  margin-right: 0.5rem;
  border: 1px solid #0004;
  vertical-align: -0.1em;
}
</style>
