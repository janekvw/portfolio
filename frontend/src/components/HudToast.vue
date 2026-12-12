<script setup>
import { onMounted, onUnmounted, ref } from 'vue'
import { useI18n } from 'vue-i18n'
import { PACK_EVENT } from '../pack-howls'
import { QUEST_EVENT } from '../quests'
import { questIcons } from '../quest-icons'
import { iconPath, reactionIcons } from '../reaction-icons'
import { playSound } from '../sound'

// Small messages just above the HUD: finished quests, and the pack howling along.
// One at a time, so they never cover each other.
const { t, locale } = useI18n({ useScope: 'global' })
const pawPath = iconPath(reactionIcons.PAW)
const current = ref(null)
const waiting = []
let timer

function show() {
  if (current.value || !waiting.length) return
  current.value = waiting.shift()
  if (current.value.quest) playSound('confirm')
  timer = setTimeout(hide, current.value.quest ? 4000 : 2600)
}
function hide() {
  current.value = null
  setTimeout(show, 300)
}
function questDone(event) {
  waiting.push({ quest: event.detail })
  show()
}
// Fast howling must not build a queue: each kind has one message, which updates in
// place and stays a little longer while howls keep coming.
function howled({ detail }) {
  const own = detail.kind === 'own'
  const open = [current.value, ...waiting].find((item) => item && (own ? item.own : item.others))
  if (!open) {
    waiting.push(own ? { own: detail.number } : { others: 1 })
    return show()
  }
  // Responses can arrive out of order; the highest number is the latest howl.
  if (own) open.own = Math.max(open.own, detail.number)
  else open.others++
  if (open === current.value) {
    clearTimeout(timer)
    timer = setTimeout(hide, 2600)
  }
}
const format = (number) => new Intl.NumberFormat(locale.value).format(number)
onMounted(() => {
  window.addEventListener(QUEST_EVENT, questDone)
  window.addEventListener(PACK_EVENT, howled)
})
onUnmounted(() => {
  window.removeEventListener(QUEST_EVENT, questDone)
  window.removeEventListener(PACK_EVENT, howled)
  clearTimeout(timer)
})
</script>

<template>
  <!-- A live region that always exists, so screen readers announce each message. -->
  <div class="hud-toast-region" aria-live="polite" aria-atomic="true">
    <p v-if="current?.quest" class="hud-toast">
      <component :is="questIcons[current.quest]" :size="22" aria-hidden="true" />
      <span>{{ t('quests.toast', { title: t(`quests.items.${current.quest}.title`) }) }}</span>
    </p>
    <p v-else-if="current" class="hud-toast is-small">
      <svg class="hud-toast-paw" viewBox="0 0 9 9" shape-rendering="crispEdges" aria-hidden="true">
        <path :d="pawPath" />
      </svg>
      <span v-if="current.others">{{
        t('pack.others', { count: current.others }, current.others)
      }}</span>
      <span v-else>{{ t('pack.number', { number: format(current.own) }) }}</span>
    </p>
  </div>
</template>

<style scoped>
.hud-toast-region {
  position: fixed;
  left: 1.25rem;
  /* Just above the HUD (SiteHud.vue) in the same corner. */
  bottom: calc(5rem + env(safe-area-inset-bottom, 0px));
  z-index: 45;
  pointer-events: none;
}
.hud-toast {
  --frame: var(--px-ember);
  --frame-extra: calc(var(--px) * 2) calc(var(--px) * 2) 0 var(--px) var(--px-shadow);
  display: flex;
  align-items: center;
  gap: 0.75rem;
  max-width: min(22rem, calc(100vw - 2.5rem));
  margin: var(--px);
  padding: 0.75rem 1rem;
  background: var(--px-panel);
  color: var(--px-text);
  box-shadow:
    0 calc(-1 * var(--px)) 0 0 var(--frame),
    0 var(--px) 0 0 var(--frame),
    calc(-1 * var(--px)) 0 0 0 var(--frame),
    var(--px) 0 0 0 var(--frame),
    var(--frame-extra);
  animation: hud-toast-arrive 240ms steps(3);
}
/* The pack's messages are lighter than a finished quest. */
.hud-toast.is-small {
  --frame: var(--px-line);
  gap: 0.5rem;
  padding: 0.4rem 0.75rem;
  font-size: 0.9rem;
}
.hud-toast svg {
  flex-shrink: 0;
  color: var(--px-ember);
}
.hud-toast-paw {
  width: 18px;
  height: 18px;
  fill: var(--px-ember);
}
/* Above the HUD column on wide screens (SiteHud.vue). */
@media (min-width: 1180px) {
  .hud-toast-region {
    bottom: 18rem;
  }
}
@keyframes hud-toast-arrive {
  from {
    transform: translateY(1.5rem);
  }
}
@media (prefers-reduced-motion: reduce) {
  .hud-toast {
    animation: none;
  }
}
</style>
