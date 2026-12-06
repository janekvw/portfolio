<script setup>
import { computed, onUnmounted, ref, watch } from 'vue'
import { RouterLink, useRoute, useRouter } from 'vue-router'
import { useI18n } from 'vue-i18n'
import { IconArrowUpRight } from '../icons.js'
import ResponsiveImage from '../components/ResponsiveImage.vue'
import { fetchPublicContent, journalListUrl } from '../public-content'

const { t, locale } = useI18n()
const route = useRoute()
const router = useRouter()
const entries = ref([])
const page = ref(0)
const pages = ref(0)
const loading = ref(true)
const error = ref(false)
const query = ref('')
const activeSearch = computed(() => (typeof route.query.q === 'string' ? route.query.q.trim() : ''))
watch(
  activeSearch,
  (value) => {
    query.value = value
  },
  { immediate: true },
)
let request
async function load() {
  request?.abort()
  const current = new AbortController()
  request = current
  loading.value = true
  error.value = false
  const requestedPage = /^\d+$/.test(String(route.query.page || '0'))
    ? Number(route.query.page || 0)
    : 0
  try {
    const response = await fetchPublicContent(journalListUrl(requestedPage, activeSearch.value), {
      headers: { 'Accept-Language': locale.value },
      signal: current.signal,
    })
    if (!response.ok) throw new Error('journal')
    const data = await response.json()
    if (current.signal.aborted) return
    entries.value = data.items
    page.value = data.page
    pages.value = data.totalPages
  } catch {
    if (!current.signal.aborted) error.value = true
  } finally {
    if (!current.signal.aborted) loading.value = false
  }
}
function turnPage(next) {
  router.push({
    name: 'journal',
    query: {
      ...(activeSearch.value ? { q: activeSearch.value } : {}),
      ...(next ? { page: next } : {}),
    },
  })
}
function runSearch() {
  const term = query.value.trim()
  router.push({ name: 'journal', query: term ? { q: term } : {} })
}
function clearSearch() {
  query.value = ''
  runSearch()
}
function date(value) {
  return new Intl.DateTimeFormat(locale.value, { dateStyle: 'long' }).format(new Date(value))
}
watch([() => route.query.page, activeSearch, locale], load, { immediate: true })
onUnmounted(() => request?.abort())
</script>

<template>
  <main class="section" :aria-busy="loading">
    <div class="container is-max-desktop">
      <p class="eyebrow mb-4">{{ t('journal.label') }}</p>
      <h1 class="title is-1">{{ t('journal.heading') }}</h1>
      <p class="is-size-5 mb-6">{{ t('journal.intro') }}</p>
      <form
        role="search"
        :aria-label="t('journal.search')"
        class="pixel-panel mb-6"
        @submit.prevent="runSearch"
      >
        <label for="journal-search" class="label">{{ t('journal.search') }}</label>
        <div class="field has-addons">
          <div class="control is-expanded">
            <input
              id="journal-search"
              v-model="query"
              class="input"
              type="search"
              maxlength="120"
              :placeholder="t('journal.searchPlaceholder')"
            />
          </div>
          <div class="control">
            <button type="submit" class="button is-primary">{{ t('journal.searchButton') }}</button>
          </div>
        </div>
        <button
          v-if="activeSearch"
          type="button"
          class="button is-small is-text"
          @click="clearSearch"
        >
          {{ t('journal.clearSearch') }}
        </button>
      </form>
      <p v-if="loading" role="status">{{ t('journal.loading') }}</p>
      <div v-else-if="error" class="notification is-danger is-light" role="alert">
        <p>{{ t('journal.error') }}</p>
        <button type="button" class="button is-text mt-3" @click="load">
          {{ t('common.retry') }}
        </button>
      </div>
      <p v-else-if="!entries.length">
        {{ t(activeSearch ? 'journal.noResults' : 'journal.empty') }}
      </p>
      <div v-else class="columns is-multiline">
        <div v-for="(entry, index) in entries" :key="entry.id" class="column is-half-tablet">
          <article class="box work-card journal-card">
            <RouterLink
              v-if="entry.cover"
              :to="{ name: 'journal-entry', params: { slug: entry.slug } }"
              tabindex="-1"
              aria-hidden="true"
              ><ResponsiveImage
                :image="entry.cover"
                :eager="index === 0"
                sizes="(max-width: 768px) calc(100vw - 48px), 460px"
                class="card-cover mb-5"
            /></RouterLink>
            <time class="eyebrow" :datetime="entry.publishedAt">{{ date(entry.publishedAt) }}</time>
            <h2 class="title is-4 mt-3">
              <RouterLink :to="{ name: 'journal-entry', params: { slug: entry.slug } }">{{
                entry.title
              }}</RouterLink>
            </h2>
            <p class="mb-4">{{ entry.summary }}</p>
            <RouterLink
              :to="{ name: 'journal-entry', params: { slug: entry.slug } }"
              class="is-inline-flex is-align-items-center"
              >{{ t('journal.read') }}<IconArrowUpRight :size="18" class="ml-2" aria-hidden="true"
            /></RouterLink>
          </article>
        </div>
      </div>
      <nav
        v-if="!loading && !error && pages > 1"
        class="pagination mt-6"
        :aria-label="t('journal.pagination')"
      >
        <button
          class="pagination-previous"
          type="button"
          :disabled="page === 0"
          @click="turnPage(page - 1)"
        >
          {{ t('journal.previous') }}
        </button>
        <button
          class="pagination-next"
          type="button"
          :disabled="page + 1 >= pages"
          @click="turnPage(page + 1)"
        >
          {{ t('journal.next') }}
        </button>
        <p>{{ t('journal.page', { current: page + 1, total: pages }) }}</p>
      </nav>
    </div>
  </main>
</template>
