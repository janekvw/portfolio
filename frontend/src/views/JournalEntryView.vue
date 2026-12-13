<script setup>
import { computed, onUnmounted, ref, watch } from 'vue'
import { RouterLink, useRoute } from 'vue-router'
import { useI18n } from 'vue-i18n'
import { IconArrowLeft } from '../icons.js'
import ResponsiveImage from '../components/ResponsiveImage.vue'
import ReactionBar from '../components/ReactionBar.vue'
import ReadCounter from '../components/ReadCounter.vue'
import MarkdownContent from '../components/MarkdownContent.vue'
import { fetchPublicContent } from '../public-content'
import { setPageMeta } from '../page-meta'

const { t, locale } = useI18n()
const route = useRoute()
const entry = ref(null)
const loading = ref(true)
const missing = ref(false)
const error = ref(false)
let request
const minutes = computed(() =>
  Math.max(1, Math.ceil((entry.value?.body.trim().split(/\s+/).length || 0) / 200)),
)
const date = computed(() =>
  entry.value
    ? new Intl.DateTimeFormat(locale.value, { dateStyle: 'long' }).format(
        new Date(entry.value.publishedAt),
      )
    : '',
)
async function load() {
  request?.abort()
  const current = new AbortController()
  request = current
  loading.value = true
  missing.value = false
  error.value = false
  entry.value = null
  try {
    const response = await fetchPublicContent(
      `/api/journal/${encodeURIComponent(route.params.slug)}`,
      {
        headers: { 'Accept-Language': locale.value },
        signal: current.signal,
      },
    )
    if (current.signal.aborted) return
    if (response.status === 404) {
      missing.value = true
      document.title = t('journal.notFoundTitle')
      setPageMeta({ noindex: true })
      return
    }
    if (!response.ok) throw new Error('journal')
    const data = await response.json()
    if (current.signal.aborted) return
    entry.value = data
    document.title = `${data.title} | Janek`
    setPageMeta({ description: data.summary })
  } catch {
    if (!current.signal.aborted) error.value = true
  } finally {
    if (!current.signal.aborted) loading.value = false
  }
}
watch([() => route.params.slug, locale], load, { immediate: true })
onUnmounted(() => request?.abort())
</script>

<template>
  <main class="section" :aria-busy="loading">
    <div class="container is-max-desktop">
      <RouterLink :to="{ name: 'journal' }" class="button is-text mb-6"
        ><IconArrowLeft :size="18" class="mr-2" aria-hidden="true" />{{
          t('journal.back')
        }}</RouterLink
      >
      <p v-if="loading" role="status">{{ t('journal.loading') }}</p>
      <section v-else-if="missing">
        <h1 class="title is-2">{{ t('journal.notFound') }}</h1>
        <p>{{ t('journal.missing') }}</p>
      </section>
      <div v-else-if="error" class="notification is-danger is-light" role="alert">
        <p>{{ t('journal.error') }}</p>
        <button type="button" class="button is-text mt-3" @click="load">
          {{ t('common.retry') }}
        </button>
      </div>
      <article v-else-if="entry">
        <p class="eyebrow mb-4">
          <time :datetime="entry.publishedAt">{{ date }}</time> ·
          {{ t('journal.readTime', { minutes }) }}
        </p>
        <h1 class="title is-1 is-size-2-mobile">{{ entry.title }}</h1>
        <ReadCounter :id="entry.id" :key="entry.id" type="JOURNAL" />
        <p class="is-size-5 mb-6">{{ entry.summary }}</p>
        <ResponsiveImage v-if="entry.cover" :image="entry.cover" eager class="journal-cover mb-6" />
        <MarkdownContent :text="entry.body" />
        <ReactionBar :id="entry.id" :key="entry.id" type="JOURNAL" />
      </article>
    </div>
  </main>
</template>
