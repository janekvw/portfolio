<script setup>
import { computed, nextTick, onMounted, onUnmounted, ref, watch } from 'vue'
import { useI18n } from 'vue-i18n'
import { RouterLink, useRoute } from 'vue-router'
import { IconSearch, IconX } from '../icons'
import { completeQuest } from '../quests'
import { OPEN_SEARCH_EVENT, isTypingTarget, latestRequest, resultCount } from '../site-search'

const { t, locale } = useI18n({ useScope: 'global' })
const route = useRoute()
const dialog = ref(null)
const button = ref(null)
const input = ref(null)
const query = ref('')
const results = ref(null)
const searching = ref(false)
const failed = ref(false)
const run = latestRequest()
const groups = ['pages', 'projects', 'journal']
const total = computed(() => resultCount(results.value))
let pause

async function open() {
  if (dialog.value.open) return
  dialog.value.showModal()
  await nextTick()
  input.value.focus()
  input.value.select()
}
function close() {
  if (dialog.value?.open) dialog.value.close()
}
// Clicking the dimmed area outside the panel closes the dialog.
function closeOnBackdrop(event) {
  if (event.target === dialog.value) close()
}

async function search() {
  const text = query.value.trim()
  if (text.length < 2) {
    run(async () => null)
    results.value = null
    searching.value = false
    return
  }
  searching.value = true
  failed.value = false
  try {
    const outcome = await run(async (signal) => {
      const response = await fetch(`/api/search?q=${encodeURIComponent(text)}`, {
        headers: { 'Accept-Language': locale.value },
        signal,
      })
      if (!response.ok) throw new Error(`Search failed with ${response.status}`)
      return response.json()
    })
    if (!outcome) return
    results.value = outcome.value
    if (resultCount(outcome.value) > 0) completeQuest('seeker')
    searching.value = false
  } catch {
    results.value = null
    failed.value = true
    searching.value = false
  }
}
// Wait for a short pause in typing instead of sending a request per key.
watch(query, () => {
  clearTimeout(pause)
  pause = setTimeout(search, 250)
})
watch(locale, () => {
  if (dialog.value?.open) search()
})
watch(() => route.fullPath, close)

function useSuggestion() {
  query.value = results.value.suggestion
  input.value.focus()
}

function shortcut(event) {
  if (event.key !== '/' || event.ctrlKey || event.metaKey || event.altKey) return
  if (isTypingTarget(event.target) || dialog.value?.open) return
  event.preventDefault()
  open()
}
onMounted(() => {
  document.addEventListener('keydown', shortcut)
  window.addEventListener(OPEN_SEARCH_EVENT, open)
})
onUnmounted(() => {
  document.removeEventListener('keydown', shortcut)
  window.removeEventListener(OPEN_SEARCH_EVENT, open)
  clearTimeout(pause)
})
</script>

<template>
  <button
    ref="button"
    type="button"
    class="search-toggle"
    :aria-label="t('search.open')"
    :title="t('search.open')"
    aria-haspopup="dialog"
    @click="open"
  >
    <IconSearch :size="20" aria-hidden="true" />
  </button>
  <dialog
    ref="dialog"
    class="site-search"
    aria-labelledby="site-search-title"
    @click="closeOnBackdrop"
  >
    <div class="site-search-panel pixel-panel">
      <div class="site-search-header">
        <h2 id="site-search-title" class="site-search-title">{{ t('search.title') }}</h2>
        <button
          type="button"
          class="button is-small site-search-close"
          :aria-label="t('search.close')"
          @click="close"
        >
          <IconX :size="18" aria-hidden="true" />
        </button>
      </div>
      <form role="search" @submit.prevent="search">
        <label class="label" for="site-search-input">{{ t('search.label') }}</label>
        <input
          id="site-search-input"
          ref="input"
          v-model="query"
          class="input"
          type="search"
          maxlength="120"
          autocomplete="off"
          :placeholder="t('search.placeholder')"
        />
      </form>
      <p class="site-search-status" role="status">
        <template v-if="searching">{{ t('search.searching') }}</template>
        <template v-else-if="failed">{{ t('search.error') }}</template>
        <template v-else-if="results && total">{{ t('search.found', { count: total }) }}</template>
        <template v-else-if="results">{{ t('search.none', { query: results.query }) }}</template>
        <template v-else>{{ t('search.hint') }}</template>
      </p>
      <p v-if="results?.suggestion && !searching" class="site-search-suggestion">
        {{ t('search.suggestion') }}
        <button type="button" class="button is-small px-cursor" @click="useSuggestion">
          {{ results.suggestion }}
        </button>
      </p>
      <div v-if="results && total" class="site-search-results">
        <section
          v-for="group in groups.filter((name) => results[name].length)"
          :key="group"
          :aria-labelledby="`site-search-${group}`"
        >
          <h3 :id="`site-search-${group}`" class="eyebrow">{{ t(`search.${group}`) }}</h3>
          <ul>
            <li v-for="hit in results[group]" :key="hit.path">
              <RouterLink :to="hit.path" class="site-search-hit" @click="close">
                <span class="site-search-hit-title">{{ hit.title }}</span>
                <span v-if="hit.summary" class="site-search-hit-summary">{{ hit.summary }}</span>
              </RouterLink>
            </li>
          </ul>
        </section>
      </div>
    </div>
  </dialog>
</template>

<style scoped>
.search-toggle {
  display: none;
}
.is-retro .search-toggle {
  display: inline-grid;
  place-items: center;
  width: 44px;
  height: 44px;
  margin: var(--px);
  padding: 0;
  border: 0;
  background: var(--px-panel);
  color: var(--px-text);
  cursor: pointer;
}
.is-retro .search-toggle:hover {
  --frame: var(--px-ember);
  color: var(--px-ember);
}

/* On desktop the button joins the controls group: the same spacing as the controls
   (0.75rem plus the pixel frame margin) instead of the wider gap between header parts. */
@media (min-width: 1024px) {
  .is-retro .search-toggle {
    margin-left: calc(0.75rem + var(--px) - var(--header-gap));
  }
}

/* The dialog itself is only a positioned layer; the pixel panel inside is the window. */
.site-search {
  width: min(40rem, calc(100vw - 2rem));
  max-height: calc(100dvh - 4rem);
  margin: 8vh auto auto;
  padding: var(--px);
  overflow: visible;
  border: 0;
  background: transparent;
  color: var(--px-text);
}
.site-search::backdrop {
  background: rgb(12 10 28 / 70%);
}
.site-search-panel {
  display: flex;
  flex-direction: column;
  gap: 0.75rem;
  max-height: calc(100dvh - 4rem - 8vh);
  padding: 1.25rem clamp(1rem, 3vw, 1.75rem) 1.5rem;
}
.site-search-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
}
.site-search-title {
  margin: 0;
  font-size: 1.4rem;
  font-weight: 700;
}
.site-search-close {
  width: 40px;
  padding: 0;
}
.site-search-status {
  min-height: 1.5em;
  color: var(--px-muted);
}
.site-search-suggestion {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 0.5rem;
}
.site-search-results {
  overflow-y: auto;
  padding-right: 0.25rem;
}
.site-search-results section + section {
  margin-top: 1.25rem;
}
.site-search-results .eyebrow {
  margin-bottom: 0.4rem;
}
.site-search-hit {
  display: grid;
  gap: 0.15rem;
  padding: 0.6rem 0.75rem;
  color: var(--px-text);
}
.site-search-hit:is(:hover, :focus-visible) {
  background: var(--px-raised);
  color: var(--px-text);
}
.site-search-hit-title {
  font-weight: 700;
}
.site-search-hit-summary {
  color: var(--px-muted);
  font-size: 0.9rem;
  line-height: 1.5;
}
</style>
