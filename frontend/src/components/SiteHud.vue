<script setup>
import { onMounted, onUnmounted, ref } from 'vue'
import { useI18n } from 'vue-i18n'
import BoneBag from './BoneBag.vue'
import HudDialog from './HudDialog.vue'
import QuestLog from './QuestLog.vue'
import { completeQuest, QUEST_EVENT, questLog, quests } from '../quests'
import { playSound, setSoundEnabled, soundEnabled } from '../sound'
import { IconDeviceTvOld, IconTrophy, IconVolume, IconVolumeOff } from '../icons.js'

// A small game HUD in the lower left corner: the quest log, a bag of bones for
// the wolf, and the CRT effect and sound switches. Names come from aria-label and title, not visible text.
const { t } = useI18n({ useScope: 'global' })
const done = ref(questLog.read().done.length)
const questWindow = ref(null)

function refresh() {
  done.value = questLog.read().done.length
}
onMounted(() => window.addEventListener(QUEST_EVENT, refresh))
onUnmounted(() => window.removeEventListener(QUEST_EVENT, refresh))

// The CRT screen effect is on by default; index.html applies a saved "off" before paint.
const crt = ref(document.documentElement.dataset.crt !== 'off')
function toggleCrt() {
  completeQuest('tinkerer')
  crt.value = !crt.value
  if (crt.value) delete document.documentElement.dataset.crt
  else document.documentElement.dataset.crt = 'off'
  try {
    localStorage.setItem('site-crt', crt.value ? 'on' : 'off')
  } catch {
    // Storage may be blocked; the selection still works for this visit.
  }
}
// 8-bit sounds are on by default; turning them back on plays a short confirmation.
const sound = ref(soundEnabled())
function toggleSound() {
  completeQuest('tinkerer')
  sound.value = !sound.value
  setSoundEnabled(sound.value)
  playSound('confirm')
}
</script>

<template>
  <div class="site-hud" role="group" :aria-label="t('hud.label')">
    <button
      type="button"
      class="hud-button"
      aria-haspopup="dialog"
      :aria-label="t('hud.quests', { done, total: quests.length })"
      :title="t('hud.quests', { done, total: quests.length })"
      @click="questWindow.open()"
    >
      <IconTrophy :size="22" aria-hidden="true" />
      <span class="hud-count" aria-hidden="true">{{ done }}/{{ quests.length }}</span>
    </button>
    <BoneBag />
    <button
      type="button"
      class="hud-button is-switch"
      :aria-pressed="crt"
      :aria-label="t('nav.crt')"
      :title="t('nav.crt')"
      @click="toggleCrt"
    >
      <IconDeviceTvOld :size="22" aria-hidden="true" />
    </button>
    <button
      type="button"
      class="hud-button is-switch"
      data-sound="none"
      :aria-pressed="sound"
      :aria-label="t('nav.sound')"
      :title="t('nav.sound')"
      @click="toggleSound"
    >
      <IconVolume v-if="sound" :size="22" aria-hidden="true" />
      <IconVolumeOff v-else :size="22" aria-hidden="true" />
    </button>
  </div>
  <HudDialog id="quest-log" ref="questWindow" :title="t('quests.heading')" narrow>
    <QuestLog />
  </HudDialog>
</template>

<style>
/* Not scoped: BoneBag.vue uses the same HUD button. */
.site-hud {
  position: fixed;
  left: max(1rem, env(safe-area-inset-left));
  bottom: max(1rem, env(safe-area-inset-bottom));
  z-index: 35;
  display: flex;
  gap: 0.75rem;
}
.site-hud .hud-button {
  --frame: var(--px-line, var(--site-border));
  display: inline-flex;
  align-items: center;
  justify-content: center;
  gap: 0.4rem;
  min-width: 48px;
  min-height: 48px;
  margin: var(--px, 0);
  padding: 0 0.7rem;
  border: 0;
  background: var(--px-panel, var(--site-surface));
  color: var(--px-text, var(--site-text));
  font: inherit;
  font-size: 1.05rem;
  cursor: pointer;
  box-shadow:
    0 calc(-1 * var(--px, 1px)) 0 0 var(--frame),
    0 var(--px, 1px) 0 0 var(--frame),
    calc(-1 * var(--px, 1px)) 0 0 0 var(--frame),
    var(--px, 1px) 0 0 0 var(--frame),
    calc(var(--px, 1px) * 2) calc(var(--px, 1px) * 2) 0 var(--px, 1px) var(--px-shadow, #0003);
}
.site-hud .hud-button:hover,
.site-hud .hud-button:focus-visible,
.site-hud .hud-button[aria-expanded='true'] {
  --frame: var(--px-ember, var(--site-accent));
}
.site-hud .hud-button svg {
  flex-shrink: 0;
  color: var(--px-ember, var(--site-accent));
}
/* A switched-off CRT or sound shows a dimmed icon. */
.site-hud .hud-button[aria-pressed='false'] svg {
  color: var(--px-muted, var(--site-muted));
}
.site-hud .hud-button.is-switch {
  padding: 0;
}
.site-hud .hud-count {
  color: var(--px-moss, var(--site-accent));
}
/* Phones: icons only, so the HUD and the chat button fit side by side. */
@media (max-width: 768px) {
  .site-hud {
    gap: 0.5rem;
  }
  .site-hud .hud-button {
    padding: 0;
  }
  .site-hud .hud-count {
    display: none;
  }
}
/* Wide screens: a column in the margin, next to the text instead of over it. */
@media (min-width: 1180px) {
  .site-hud {
    flex-direction: column;
  }
  .site-hud .hud-button {
    width: calc(100% - 2 * var(--px, 0px));
  }
}
</style>
