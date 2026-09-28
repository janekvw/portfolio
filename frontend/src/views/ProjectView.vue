<script setup>
import { onUnmounted, ref, watch } from 'vue'
import { RouterLink, useRoute } from 'vue-router'
import { IconArrowLeft } from '@tabler/icons-vue'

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
    const response = await fetch(`/api/projects/${encodeURIComponent(route.params.id)}`, {
      signal: currentRequest.signal,
    })
    if (currentRequest.signal.aborted) return
    if (response.status === 404 || response.status === 400) {
      notFound.value = true
      document.title = 'Project not found | Janek'
      return
    }
    if (!response.ok) throw new Error(`Request failed: ${response.status}`)
    const data = await response.json()
    if (currentRequest.signal.aborted) return
    project.value = data
    document.title = `${data.title} | Janek`
  } catch {
    if (!currentRequest.signal.aborted) {
      error.value = 'This project could not be loaded. Please try again.'
    }
  } finally {
    if (!currentRequest.signal.aborted) loading.value = false
  }
}

// Vue reuses this component when only the URL's project ID changes.
watch(() => route.params.id, loadProject, { immediate: true })
onUnmounted(() => request?.abort())
</script>

<template>
  <main class="section" :aria-busy="loading">
    <div class="container is-max-desktop">
      <RouterLink :to="{ name: 'home', hash: '#projects' }" class="button is-text mb-6">
        <IconArrowLeft :size="20" class="mr-2" aria-hidden="true" /> Back to projects
      </RouterLink>

      <p v-if="loading" role="status">Loading project…</p>
      <section v-else-if="notFound">
        <h1 class="title is-2">Project not found</h1>
        <p>This project may have been removed, or the link is incorrect.</p>
      </section>
      <div v-else-if="error" class="notification is-danger is-light" role="alert">
        <h1 class="title is-4">Unable to load project</h1>
        <p class="mb-4">{{ error }}</p>
        <button type="button" class="button is-danger is-outlined" @click="loadProject">
          Try again
        </button>
      </div>
      <article v-else-if="project" class="project-detail">
        <p class="is-size-7 is-uppercase has-text-weight-bold mb-4">Project</p>
        <h1 class="title is-1 is-size-2-mobile">{{ project.title }}</h1>
        <ul class="tags mb-5" aria-label="Technologies">
          <li v-for="technology in project.technologies" :key="technology">
            <span class="tag is-primary is-light">{{ technology }}</span>
          </li>
        </ul>
        <p class="is-size-5 project-description">{{ project.description }}</p>

        <section v-if="project.challenge?.trim()" class="mt-6" aria-labelledby="challenge-heading">
          <h2 id="challenge-heading" class="title is-3">The challenge</h2>
          <p class="project-description">{{ project.challenge }}</p>
        </section>
        <section v-if="project.approach?.trim()" class="mt-6" aria-labelledby="approach-heading">
          <h2 id="approach-heading" class="title is-3">The approach</h2>
          <p class="project-description">{{ project.approach }}</p>
        </section>
        <section v-if="project.outcome?.trim()" class="mt-6" aria-labelledby="outcome-heading">
          <h2 id="outcome-heading" class="title is-3">The outcome</h2>
          <p class="project-description">{{ project.outcome }}</p>
        </section>
      </article>
    </div>
  </main>
</template>

<style scoped>
.project-detail { overflow-wrap: anywhere; }
.project-description { white-space: pre-line; }
</style>
