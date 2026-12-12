<script setup>
import { onMounted, onUnmounted, ref } from 'vue'
import { useI18n } from 'vue-i18n'
import { RouterLink } from 'vue-router'
import { iconPath } from '../reaction-icons'
import { BONE, BONES_PER_VISIT, giveBone, hits, treats } from '../wolf-treats'
import { IconBackpack } from '../icons.js'

// The HUD bag: a few bones to drag to the wolf. Choosing a bone (click or Enter)
// gives it directly, so the game also works without dragging.
const { t } = useI18n({ useScope: 'global' })
const open = ref(false)
const root = ref(null)
const bonePath = iconPath(BONE)
let press = null
let dragged = false

function give() {
  giveBone()
}

// Pointer events cover mouse, pen and touch; capture keeps the moves coming to
// this button even when the pointer leaves it.
function startPress(event) {
  press = { x: event.clientX, y: event.clientY }
  dragged = false
  event.currentTarget.setPointerCapture(event.pointerId)
}
function movePress(event) {
  if (!press) return
  // A few pixels of wobble is still a click, not a drag.
  if (!dragged && Math.hypot(event.clientX - press.x, event.clientY - press.y) < 6) return
  dragged = true
  treats.drag = { x: event.clientX, y: event.clientY }
}
function endPress(event) {
  if (!press) return
  press = null
  if (!dragged) return
  treats.drag = null
  const dropped = { x: event.clientX, y: event.clientY }
  if (hits(dropped, treats.wolf?.getBoundingClientRect())) give()
}
function cancelPress() {
  press = null
  treats.drag = null
}
function choose() {
  // After a drag the release already decided; the click that follows does nothing.
  if (dragged) {
    dragged = false
    return
  }
  give()
}

function closeOnEscape(event) {
  if (event.key === 'Escape' && open.value) open.value = false
}
function closeOutside(event) {
  if (open.value && !treats.drag && !root.value?.contains(event.target)) open.value = false
}
onMounted(() => {
  document.addEventListener('keydown', closeOnEscape)
  document.addEventListener('pointerdown', closeOutside)
})
onUnmounted(() => {
  document.removeEventListener('keydown', closeOnEscape)
  document.removeEventListener('pointerdown', closeOutside)
  treats.drag = null
})
</script>

<template>
  <div ref="root" class="bone-bag">
    <button
      type="button"
      class="hud-button"
      :aria-expanded="open"
      aria-controls="bone-bag-panel"
      :aria-label="t('bag.label', treats.bones)"
      :title="t('bag.label', treats.bones)"
      @click="open = !open"
    >
      <IconBackpack :size="22" aria-hidden="true" />
      <span class="hud-count" aria-hidden="true">{{ treats.bones }}</span>
    </button>
    <div
      v-if="open"
      id="bone-bag-panel"
      class="bone-bag-panel"
      role="group"
      :aria-label="t('bag.title')"
    >
      <p class="bone-bag-title">{{ t('bag.title') }}</p>
      <div class="bone-slots">
        <template v-for="slot in BONES_PER_VISIT" :key="slot">
          <button
            v-if="slot <= treats.bones"
            type="button"
            class="bone-slot bone-item"
            :aria-label="t('bag.bone')"
            :disabled="!treats.wolf"
            @pointerdown="startPress"
            @pointermove="movePress"
            @pointerup="endPress"
            @pointercancel="cancelPress"
            @click="choose"
          >
            <svg viewBox="0 0 9 5" shape-rendering="crispEdges" aria-hidden="true">
              <path :d="bonePath" />
            </svg>
          </button>
          <span v-else class="bone-slot" aria-hidden="true"></span>
        </template>
      </div>
      <p class="bone-bag-hint">
        <template v-if="!treats.bones">{{ t('bag.empty') }}</template>
        <template v-else-if="treats.wolf">{{ t('bag.hint') }}</template>
        <template v-else>
          {{ t('bag.away') }}
          <RouterLink to="/" @click="open = false">{{ t('bag.goHome') }}</RouterLink>
        </template>
      </p>
    </div>
    <!-- The bone under the pointer while dragging. -->
    <svg
      v-if="treats.drag"
      class="bone-ghost"
      :style="{ left: `${treats.drag.x}px`, top: `${treats.drag.y}px` }"
      viewBox="0 0 9 5"
      shape-rendering="crispEdges"
      aria-hidden="true"
    >
      <path :d="bonePath" />
    </svg>
  </div>
</template>

<style scoped>
.bone-bag {
  position: relative;
}
.bone-bag-panel {
  --frame: var(--px-line, var(--site-border));
  position: absolute;
  bottom: calc(100% + 1rem);
  left: 0;
  width: min(17rem, calc(100vw - 2.5rem));
  margin: var(--px, 0);
  padding: 0.85rem 1rem 1rem;
  background: var(--px-panel, var(--site-surface));
  color: var(--px-text, var(--site-text));
  box-shadow:
    0 calc(-1 * var(--px, 1px)) 0 0 var(--frame),
    0 var(--px, 1px) 0 0 var(--frame),
    calc(-1 * var(--px, 1px)) 0 0 0 var(--frame),
    var(--px, 1px) 0 0 0 var(--frame),
    calc(var(--px, 1px) * 2) calc(var(--px, 1px) * 2) 0 var(--px, 1px) var(--px-shadow, #0003);
}
.bone-bag-title {
  margin-bottom: 0.6rem;
  color: var(--px-ember, var(--site-accent));
  font-size: 1.15rem;
}
.bone-slots {
  display: flex;
  gap: 0.6rem;
  margin-bottom: 0.75rem;
}
/* Inventory slots: an inset square, filled or empty. */
.bone-slot {
  display: grid;
  place-items: center;
  width: 56px;
  height: 56px;
  padding: 0;
  border: 0;
  background: var(--px-ink, #0003);
  box-shadow: inset 0 0 0 var(--px, 2px) var(--px-line, var(--site-border));
}
.bone-item {
  cursor: grab;
  /* The finger drags the bone instead of scrolling the page. */
  touch-action: none;
}
.bone-item:hover:not(:disabled),
.bone-item:focus-visible {
  box-shadow: inset 0 0 0 var(--px, 2px) var(--px-ember, var(--site-accent));
}
.bone-item:disabled {
  cursor: default;
  opacity: 0.7;
}
.bone-item svg,
.bone-ghost {
  fill: #f3ead2;
  filter: drop-shadow(2px 2px 0 rgb(12 10 28 / 55%));
}
.bone-item svg {
  width: 36px;
}
.bone-bag-hint {
  color: var(--px-muted, var(--site-muted));
  font-size: 0.95rem;
  line-height: 1.4;
}
.bone-ghost {
  position: fixed;
  z-index: 60;
  width: 54px;
  translate: -50% -50%;
  pointer-events: none;
}
/* Phones: line the panel up with the whole HUD, so it stays on the screen. */
@media (max-width: 768px) {
  .bone-bag {
    position: static;
  }
}
/* Wide screens: the HUD is a column, so the bag opens beside it. */
@media (min-width: 1180px) {
  .bone-bag-panel {
    bottom: 0;
    left: calc(100% + 1rem);
  }
}
</style>
