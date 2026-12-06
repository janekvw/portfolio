<script setup>
import { computed } from 'vue'
import { WOLF_SIZE, wolfFrames } from '../wolf-sprite.js'

// Draws one frame of the pixel wolf as SVG. Frames come from tools/wolf_sprite.py.
// `crop` limits the view to part of the 24x24 grid, e.g. the head for an avatar.
const props = defineProps({
  frame: { type: String, default: 'sit' },
  crop: { type: String, default: `0 0 ${WOLF_SIZE} ${WOLF_SIZE}` },
})

// One SVG path per color per frame keeps each frame to a handful of elements.
function pathsFor(rows) {
  const paths = {}
  rows.forEach((row, y) => {
    ;[...row].forEach((letter, x) => {
      if (letter === '.') return
      paths[letter] = (paths[letter] ?? '') + `M${x} ${y}h1v1h-1z`
    })
  })
  return Object.entries(paths).map(([letter, d]) => ({ letter, d }))
}
const frames = Object.fromEntries(
  Object.entries(wolfFrames).map(([name, rows]) => [name, pathsFor(rows)]),
)
const paths = computed(() => frames[props.frame] ?? frames.sit)
</script>

<template>
  <svg
    class="wolf-sprite"
    :viewBox="crop"
    xmlns="http://www.w3.org/2000/svg"
    shape-rendering="crispEdges"
    aria-hidden="true"
    focusable="false"
  >
    <path v-for="path in paths" :key="path.letter" :d="path.d" :class="`wolf-${path.letter}`" />
  </svg>
</template>

<style scoped>
.wolf-sprite {
  display: block;
}
/* Keep in step with PALETTE in tools/wolf_sprite.py. */
.wolf-K {
  fill: #16122e;
}
.wolf-D {
  fill: #4b4f8a;
}
.wolf-M {
  fill: #7d84c6;
}
.wolf-L {
  fill: #b4bae8;
}
.wolf-W {
  fill: #eef0ff;
}
.wolf-T {
  fill: #e0607e;
}
</style>
