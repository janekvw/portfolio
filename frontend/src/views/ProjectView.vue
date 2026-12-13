<script setup>
import { useI18n } from 'vue-i18n'
import { onUnmounted, ref, watch } from 'vue'
import { RouterLink, useRoute } from 'vue-router'
import { IconArrowLeft } from '../icons.js'
import ResponsiveImage from '../components/ResponsiveImage.vue'
import ReactionBar from '../components/ReactionBar.vue'
import ReadCounter from '../components/ReadCounter.vue'
import { fetchPublicContent } from '../public-content'
import { setPageMeta } from '../page-meta'

const { t, locale } = useI18n({ useScope: 'global' })

const route = useRoute()
const project = ref(null)
const loading = ref(true)
const notFound = ref(false)
const error = ref('')
let request

async function loadProject() {
  // Cancel older requests so a fast navigation cannot display the wrong project.
  request?.abort()
  const currentRequest = new AbortController()
  request = currentRequest
  loading.value = true
  notFound.value = false
  error.value = ''
  project.value = null

  try {
    const response = await fetchPublicContent(
      `/api/projects/${encodeURIComponent(route.params.id)}`,
      {
        headers: { 'Accept-Language': locale.value },
        signal: currentRequest.signal,
      },
    )
    if (currentRequest.signal.aborted) return
    if (response.status === 404 || response.status === 400) {
      notFound.value = true
      document.title = t('titles.projectMissing')
      setPageMeta({ noindex: true })
      return
    }
    if (!response.ok) throw new Error(`Request failed: ${response.status}`)
    const data = await response.json()
    if (currentRequest.signal.aborted) return
    project.value = data
    document.title = `${data.title} | Janek`
    setPageMeta({ description: data.description })
  } catch {
    if (!currentRequest.signal.aborted) {
      error.value = 'project.error'
    }
  } finally {
    if (!currentRequest.signal.aborted) loading.value = false
  }
}

watch(
  locale,
  () => {
    document.title = project.value
      ? `${project.value.title} | Janek`
      : t(notFound.value ? 'titles.projectMissing' : 'titles.project')
  },
  { flush: 'post' },
)

// Vue reuses this component when only the URL's project ID changes.
watch([() => route.params.id, locale], loadProject, { immediate: true })
onUnmounted(() => request?.abort())
</script>

<template>
  <main class="section" :aria-busy="loading">
    <div class="container is-max-desktop">
      <RouterLink :to="{ name: 'projects' }" class="button is-text mb-6">
        <IconArrowLeft :size="20" class="mr-2" aria-hidden="true" /> {{ t('project.back') }}
      </RouterLink>

      <p v-if="loading" role="status">{{ t('project.loading') }}</p>
      <section v-else-if="notFound">
        <h1 class="title is-2">{{ t('project.notFound') }}</h1>
        <p>{{ t('project.missing') }}</p>
      </section>
      <div v-else-if="error" class="notification is-danger is-light" role="alert">
        <h1 class="title is-4">{{ t('project.unable') }}</h1>
        <p class="mb-4">{{ t(error) }}</p>
        <button type="button" class="button is-danger is-outlined" @click="loadProject">
          {{ t('common.retry') }}
        </button>
      </div>
      <article v-else-if="project" class="project-detail">
        <p class="eyebrow mb-4">{{ t('project.label') }}</p>
        <h1 class="title is-1 is-size-2-mobile">{{ project.title }}</h1>
        <ReadCounter :id="project.id" :key="project.id" type="PROJECT" />
        <ul class="tags mb-5" :aria-label="t('common.technologies')">
          <li v-for="technology in project.technologies" :key="technology">
            <span class="tag is-primary is-light">{{ technology }}</span>
          </li>
        </ul>
        <p class="is-size-5 project-description">{{ project.description }}</p>
        <section v-if="project.images?.length" class="mt-6" :aria-label="t('media.gallery')">
          <figure v-for="(image, index) in project.images" :key="image.id" class="mb-5">
            <ResponsiveImage :image="image" :eager="index === 0" class="project-image" />
            <figcaption class="is-size-7 mt-2">{{ image.alt }}</figcaption>
          </figure>
        </section>

        <section v-if="project.challenge?.trim()" class="mt-6" aria-labelledby="challenge-heading">
          <h2 id="challenge-heading" class="title is-3">{{ t('project.challenge') }}</h2>
          <p class="project-description">{{ project.challenge }}</p>
        </section>
        <section v-if="project.approach?.trim()" class="mt-6" aria-labelledby="approach-heading">
          <h2 id="approach-heading" class="title is-3">{{ t('project.approach') }}</h2>
          <p class="project-description">{{ project.approach }}</p>
        </section>
        <section v-if="project.outcome?.trim()" class="mt-6" aria-labelledby="outcome-heading">
          <h2 id="outcome-heading" class="title is-3">{{ t('project.outcome') }}</h2>
          <p class="project-description">{{ project.outcome }}</p>
        </section>
        <ReactionBar :id="project.id" :key="project.id" type="PROJECT" />
      </article>
    </div>
  </main>
</template>

<style scoped>
.project-detail {
  overflow-wrap: anywhere;
}
.project-description {
  white-space: pre-line;
}
</style>
