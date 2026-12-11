<script setup>
import { completeQuest } from '../quests'
import { onMounted, onUnmounted, ref } from 'vue'
import { useI18n } from 'vue-i18n'
import { iconPath, reactionIcons, reactionOrder } from '../reaction-icons'
import { reactionVisitor, toggled } from '../reaction-state'

const props = defineProps({
  type: { type: String, required: true },
  id: { type: Number, required: true },
})
const { t } = useI18n()
const paths = Object.fromEntries(reactionOrder.map((name) => [name, iconPath(reactionIcons[name])]))
const summary = ref(null)
const pending = ref(new Set())
const failed = ref(false)
const request = new AbortController()
const url = `/api/reactions/${encodeURIComponent(props.type)}/${props.id}`

onMounted(async () => {
  try {
    const response = await fetch(url, {
      headers: { 'Reaction-Visitor': reactionVisitor() },
      cache: 'no-store',
      signal: request.signal,
    })
    if (response.ok) summary.value = await response.json()
  } catch {
    /* Leave reactions out when unavailable, like the read counter. */
  }
})
onUnmounted(() => request.abort())

// Show the change at once, then settle on the server's totals or roll back.
async function react(reaction) {
  if (pending.value.has(reaction)) return
  const before = summary.value
  const next = toggled(before, reaction)
  summary.value = next.summary
  failed.value = false
  pending.value = new Set(pending.value).add(reaction)
  try {
    const response = await fetch(`${url}/${reaction}`, {
      method: 'PUT',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ visitor: reactionVisitor(), active: next.active }),
      signal: request.signal,
    })
    if (!response.ok) throw new Error(`Reaction failed with ${response.status}`)
    summary.value = await response.json()
    if (next.active) completeQuest('fan')
  } catch (error) {
    if (error.name === 'AbortError') return
    summary.value = before
    failed.value = true
  } finally {
    const rest = new Set(pending.value)
    rest.delete(reaction)
    pending.value = rest
  }
}
</script>

<template>
  <section v-if="summary" class="reaction-bar" :aria-label="t('reactions.title')">
    <p class="reaction-prompt">{{ t('reactions.prompt') }}</p>
    <div class="reaction-buttons">
      <button
        v-for="reaction in reactionOrder"
        :key="reaction"
        type="button"
        class="button reaction-button"
        :class="`is-${reaction.toLowerCase()}`"
        :aria-pressed="summary.mine.includes(reaction)"
        :data-sound="summary.mine.includes(reaction) ? 'cancel' : 'confirm'"
        :aria-label="
          t('reactions.label', {
            name: t(`reactions.${reaction.toLowerCase()}`),
            count: summary.counts[reaction] ?? 0,
          })
        "
        :aria-busy="pending.has(reaction)"
        @click="react(reaction)"
      >
        <svg viewBox="0 0 9 9" shape-rendering="crispEdges" aria-hidden="true" focusable="false">
          <path :d="paths[reaction]" />
        </svg>
        <span class="reaction-count" aria-hidden="true">{{ summary.counts[reaction] ?? 0 }}</span>
      </button>
    </div>
    <p class="reaction-status" role="status">
      <template v-if="failed">{{ t('reactions.failed') }}</template>
    </p>
  </section>
</template>

<style scoped>
.reaction-bar {
  margin-top: 3rem;
  padding-top: 1.5rem;
  border-top: var(--px) dashed var(--px-line);
}
.reaction-prompt {
  margin-bottom: 0.75rem;
  color: var(--px-muted);
}
.reaction-buttons {
  display: flex;
  flex-wrap: wrap;
  gap: calc(var(--px) * 4);
}
/* A pixel-framed button; pressed reactions light up in their own color. */
.is-retro .reaction-button {
  --frame: var(--px-line);
  gap: 0.5rem;
  min-width: 4.5rem;
  height: 44px;
  margin: var(--px);
  padding-inline: 0.75rem;
  background: var(--px-panel);
  color: var(--px-text);
}
.is-retro .reaction-button:hover {
  --frame: var(--px-ember);
  background: var(--px-raised);
}
.is-retro .reaction-button[aria-pressed='true'] {
  --frame: var(--px-ember);
  background: var(--px-raised);
}
.reaction-button svg {
  width: 18px;
  height: 18px;
  fill: var(--px-muted);
}
.reaction-button[aria-pressed='true'].is-heart svg {
  fill: var(--px-berry);
}
.reaction-button[aria-pressed='true'].is-star svg {
  fill: var(--px-ember);
}
.reaction-button[aria-pressed='true'].is-idea svg {
  fill: var(--px-moss);
}
.reaction-button[aria-pressed='true'].is-paw svg {
  fill: #7d84c6;
}
.reaction-count {
  font-variant-numeric: tabular-nums;
}
.reaction-status {
  min-height: 1.5em;
  margin-top: 0.5rem;
  color: var(--px-berry);
}
</style>
