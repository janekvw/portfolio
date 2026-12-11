<script setup>
import { computed, onMounted, onUnmounted, ref } from 'vue'
import { useI18n } from 'vue-i18n'
import { QUEST_EVENT, questLog, quests } from '../quests'
import { questIcons } from '../quest-icons'
import { IconCheck, IconLock } from '../icons.js'

const { t } = useI18n({ useScope: 'global' })
const done = ref(questLog.read().done)
const count = computed(() => done.value.length)

function refresh() {
  done.value = questLog.read().done
}
function startOver() {
  if (!window.confirm(t('quests.confirmReset'))) return
  questLog.reset()
  refresh()
}
onMounted(() => window.addEventListener(QUEST_EVENT, refresh))
onUnmounted(() => window.removeEventListener(QUEST_EVENT, refresh))
</script>

<template>
  <div class="quest-log">
    <p class="quest-progress">
      {{ t('quests.progress', { done: count, total: quests.length }) }}
    </p>
    <ul class="quest-list">
      <li v-for="quest in quests" :key="quest" :class="{ 'is-done': done.includes(quest) }">
        <component
          :is="done.includes(quest) ? questIcons[quest] : IconLock"
          class="quest-icon"
          :size="20"
          aria-hidden="true"
        />
        <span class="quest-text">
          <strong>{{ t(`quests.items.${quest}.title`) }}</strong>
          <small>{{ t(`quests.items.${quest}.goal`) }}</small>
        </span>
        <IconCheck v-if="done.includes(quest)" class="quest-check" :size="20" aria-hidden="true" />
        <span class="is-sr-only">{{
          t(done.includes(quest) ? 'quests.done' : 'quests.open')
        }}</span>
      </li>
    </ul>
    <button v-if="count" type="button" class="quest-reset" @click="startOver">
      {{ t('quests.reset') }}
    </button>
  </div>
</template>

<style scoped>
.quest-log {
  display: grid;
  gap: 0.75rem;
}
.quest-progress {
  color: var(--px-ember, var(--site-accent));
}
/* One line per quest, like an achievements list. */
.quest-list li {
  display: flex;
  align-items: center;
  gap: 0.75rem;
  padding: 0.45rem 0;
  border-bottom: var(--px, 1px) dotted var(--px-line, var(--site-border));
  color: var(--px-muted, var(--site-muted));
}
.quest-list li:last-child {
  border-bottom: 0;
}
.quest-list li.is-done {
  color: var(--px-text, var(--site-text));
}
.quest-icon {
  flex-shrink: 0;
}
.is-done .quest-icon {
  color: var(--px-ember, var(--site-accent));
}
.quest-text {
  display: grid;
  flex: 1;
  line-height: 1.3;
}
.quest-text strong {
  color: inherit;
  font-weight: 500;
}
.quest-text small {
  color: var(--px-muted, var(--site-muted));
  font-size: 0.85rem;
}
.quest-check {
  flex-shrink: 0;
  color: var(--px-moss, var(--site-accent));
}
.quest-reset {
  justify-self: start;
  padding: 0;
  border: 0;
  background: none;
  color: var(--px-muted, var(--site-muted));
  font: inherit;
  font-size: 0.85rem;
  text-decoration: underline;
  cursor: pointer;
}
</style>
