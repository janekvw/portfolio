<script setup>
import { onMounted, onUnmounted, ref } from 'vue'
import { useI18n } from 'vue-i18n'
import { QUEST_EVENT } from '../quests'
import { questIcons } from '../quest-icons'
import { playSound } from '../sound'

const { t } = useI18n({ useScope: 'global' })
const current = ref(null)
const waiting = []
let timer

// One message at a time; quests finished together wait their turn.
function show() {
  if (current.value || !waiting.length) return
  current.value = waiting.shift()
  playSound('confirm')
  timer = setTimeout(() => {
    current.value = null
    setTimeout(show, 300)
  }, 4000)
}
function completed(event) {
  waiting.push(event.detail)
  show()
}
onMounted(() => window.addEventListener(QUEST_EVENT, completed))
onUnmounted(() => {
  window.removeEventListener(QUEST_EVENT, completed)
  clearTimeout(timer)
})
</script>

<template>
  <!-- A live region that always exists, so screen readers announce each quest. -->
  <div class="quest-toast-region" aria-live="polite" aria-atomic="true">
    <p v-if="current" class="quest-toast">
      <component :is="questIcons[current]" :size="22" aria-hidden="true" />
      <span>{{ t('quests.toast', { title: t(`quests.items.${current}.title`) }) }}</span>
    </p>
  </div>
</template>

<style scoped>
.quest-toast-region {
  position: fixed;
  left: 1.25rem;
  /* Just above the HUD (SiteHud.vue) in the same corner. */
  bottom: calc(5rem + env(safe-area-inset-bottom, 0px));
  z-index: 45;
  pointer-events: none;
}
.quest-toast {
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
  animation: quest-arrive 240ms steps(3);
}
.quest-toast svg {
  flex-shrink: 0;
  color: var(--px-ember);
}
@keyframes quest-arrive {
  from {
    transform: translateY(1.5rem);
  }
}
@media (prefers-reduced-motion: reduce) {
  .quest-toast {
    animation: none;
  }
}
</style>
