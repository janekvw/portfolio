<script setup>
import { onMounted, onUnmounted, ref } from 'vue'
import { useI18n } from 'vue-i18n'
import { RouterLink } from 'vue-router'
import { createPicture, paint, SIZE } from '../canvas-state'
import { firstMelody, ROWS, STEPS } from '../melody'
import { createRun } from '../wolf-run'
import { drawScene, VIEW_HEIGHT } from '../wolf-run-art'

const { t } = useI18n({ useScope: 'global' })
const gameScreen = ref(null)
const canvasScreen = ref(null)
const melody = firstMelody()
const controller = new AbortController()
// The row colors of the melody maker.
const rowColors = [
  '#e0607e',
  '#e8871e',
  '#f4c542',
  '#6cc177',
  '#3fa7a0',
  '#4f8fd8',
  '#7d72e0',
  '#b868c8',
  '#cfc9e6',
  '#ecca9c',
  '#b9794a',
]

onMounted(async () => {
  // A still of the game: a wolf on its way to the first obstacles.
  const run = createRun(11)
  for (let tick = 0; tick < 100; tick++) run.step(false)
  drawScene(gameScreen.value.getContext('2d'), 200, run)
  try {
    const response = await fetch('/api/canvas', { cache: 'no-store', signal: controller.signal })
    if (!response.ok) return
    const picture = createPicture()
    picture.load((await response.json()).cells)
    paint(canvasScreen.value, picture.colorAt)
  } catch {
    // The cabinet then shows an empty canvas; its page explains a failure.
  }
})
onUnmounted(() => controller.abort())
</script>

<template>
  <main class="section">
    <div class="container is-max-desktop">
      <h1 class="title is-1">{{ t('arcade.heading') }}</h1>
      <p class="is-size-5 mb-6">{{ t('arcade.description') }}</p>
      <div class="cabinets">
        <RouterLink :to="{ name: 'wolf-run' }" class="cabinet" data-sound="confirm">
          <h2 class="cabinet-marquee">{{ t('game.name') }}</h2>
          <span class="cabinet-screen">
            <canvas ref="gameScreen" width="200" :height="VIEW_HEIGHT" aria-hidden="true"></canvas>
          </span>
          <span class="cabinet-controls" aria-hidden="true"><i></i><b></b><b></b></span>
          <span class="cabinet-text">{{ t('arcade.game') }}</span>
        </RouterLink>
        <RouterLink :to="{ name: 'canvas' }" class="cabinet is-canvas" data-sound="confirm">
          <h2 class="cabinet-marquee">{{ t('canvas.name') }}</h2>
          <span class="cabinet-screen is-paper">
            <canvas ref="canvasScreen" :width="SIZE" :height="SIZE" aria-hidden="true"></canvas>
          </span>
          <span class="cabinet-controls" aria-hidden="true"><i></i><b></b><b></b></span>
          <span class="cabinet-text">{{ t('arcade.canvas') }}</span>
        </RouterLink>
        <RouterLink :to="{ name: 'melody' }" class="cabinet is-melody" data-sound="confirm">
          <h2 class="cabinet-marquee">{{ t('melody.name') }}</h2>
          <span class="cabinet-screen">
            <svg :viewBox="`-1 -1 ${STEPS + 2} ${ROWS + 2}`" aria-hidden="true">
              <template v-for="(row, y) in melody.cells" :key="y">
                <rect
                  v-for="(on, x) in row"
                  :key="x"
                  :x="x + 0.08"
                  :y="y + 0.08"
                  width="0.84"
                  height="0.84"
                  :fill="on ? rowColors[y] : '#30285e'"
                />
              </template>
            </svg>
          </span>
          <span class="cabinet-controls" aria-hidden="true"><i></i><b></b><b></b></span>
          <span class="cabinet-text">{{ t('arcade.melody') }}</span>
        </RouterLink>
      </div>
    </div>
  </main>
</template>

<style scoped>
.cabinets {
  display: grid;
  gap: 2.5rem;
  grid-template-columns: repeat(auto-fill, minmax(min(100%, 16rem), 1fr));
}
/* A cabinet keeps its own colors in both themes, like a machine in a room. */
.cabinet {
  --body: #4d4291;
  --edge: #0c0a1c;
  --sign: #f4a940;
  display: flex;
  flex-direction: column;
  color: #eae6ff;
  background: var(--body);
  box-shadow:
    0 -4px 0 0 var(--edge),
    0 4px 0 0 var(--edge),
    -4px 0 0 0 var(--edge),
    4px 0 0 0 var(--edge),
    12px 12px 0 0 var(--px-shadow, #0003);
}
.cabinet.is-canvas {
  --body: #2c6a6a;
  --sign: #6cc177;
}
.cabinet.is-melody {
  --body: #8a3a5e;
  --sign: #ff9db5;
}
.cabinet:hover,
.cabinet:focus-visible {
  color: #fff;
  translate: 0 -4px;
}
.cabinet-marquee {
  padding: 0.75rem 1rem;
  background: var(--sign);
  color: #0c0a1c;
  font-size: 1.5rem;
  font-weight: 700;
  text-align: center;
  box-shadow: 0 4px 0 0 var(--edge);
}
.cabinet-screen {
  display: flex;
  justify-content: center;
  aspect-ratio: 4 / 3;
  margin: 2rem 1.5rem 1.5rem;
  background: #16122e;
  box-shadow: 0 0 0 12px var(--edge);
}
.cabinet-screen.is-paper {
  background: #e9e4f7;
}
.cabinet-screen svg {
  width: 100%;
  height: 100%;
}
.cabinet-screen canvas {
  height: 100%;
  image-rendering: pixelated;
}
/* The control panel: a stick and two buttons. */
.cabinet-controls {
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 1.25rem;
  padding: 1rem;
  background: rgb(12 10 28 / 35%);
}
.cabinet-controls i {
  width: 28px;
  height: 44px;
  margin-right: 1.5rem;
  /* Knob, stick and base, stacked from front to back. */
  background:
    linear-gradient(#e0607e, #e0607e) top / 20px 16px no-repeat,
    linear-gradient(#0c0a1c, #0c0a1c) bottom / 28px 10px no-repeat,
    linear-gradient(#b9b1e0, #b9b1e0) center / 8px 100% no-repeat;
}
.cabinet-controls b {
  width: 20px;
  height: 20px;
  background: var(--sign);
  box-shadow: 0 6px 0 0 #0c0a1c;
}
.cabinet-text {
  flex: 1;
  padding: 1.25rem 1.5rem 1.5rem;
  text-align: center;
}
@media (prefers-reduced-motion: reduce) {
  .cabinet:hover,
  .cabinet:focus-visible {
    translate: none;
  }
}
</style>
