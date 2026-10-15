<script setup>
import { useI18n } from 'vue-i18n'
import { onUnmounted, ref, watch } from 'vue'
import { RouterLink } from 'vue-router'
import { IconArrowUpRight } from '../icons.js'
import ResponsiveImage from './ResponsiveImage.vue'
import { fetchPublicContent } from '../public-content'

const { t, locale } = useI18n({ useScope: 'global' })

const props = defineProps({ limit: { type: Number, default: 0 }, eagerFirst: Boolean })
const projects = ref([])
const loading = ref(true)
const error = ref('')
let request

async function loadProjects() {
  request?.abort()
  const currentRequest = new AbortController()
  request = currentRequest
  loading.value = true
  error.value = ''

  try {
    const response = await fetchPublicContent('/api/projects', {
      headers: { 'Accept-Language': locale.value },
      signal: currentRequest.signal,
    })
    if (!response.ok) throw new Error(`Request failed: ${response.status}`)
    const data = await response.json()
    if (!currentRequest.signal.aborted) projects.value = data
  } catch {
    if (!currentRequest.signal.aborted) error.value = 'projects.error'
  } finally {
    if (!currentRequest.signal.aborted) loading.value = false
  }
}

watch(locale, loadProjects, { immediate: true })
onUnmounted(() => request?.abort())
</script>

<template>
  <div :aria-busy="loading">
    <p v-if="loading" role="status">{{ t('projects.loading') }}</p>
    <div v-else-if="error" role="alert" class="notification is-danger is-light">
      <p class="mb-4">{{ t(error) }}</p>
      <button type="button" class="button is-danger is-outlined" @click="loadProjects">
        {{ t('common.retry') }}
      </button>
    </div>
    <p v-else-if="projects.length === 0">{{ t('projects.empty') }}</p>
    <div v-else class="columns is-multiline">
      <div
        v-for="(project, index) in props.limit ? projects.slice(0, props.limit) : projects"
        :key="project.id"
        :class="['column', projects.length === 1 ? 'is-full' : 'is-half-tablet']"
      >
        <article class="box work-card">
          <ResponsiveImage
            v-if="project.images?.length"
            :image="project.images[0]"
            :eager="props.eagerFirst && index === 0"
            :sizes="
              projects.length === 1
                ? '(max-width: 768px) calc(100vw - 48px), 960px'
                : '(max-width: 768px) calc(100vw - 48px), 460px'
            "
            class="card-cover mb-5"
          />
          <h3 class="title is-4">
            <RouterLink :to="{ name: 'project', params: { id: project.id } }">
              {{ project.title }}
            </RouterLink>
          </h3>
          <p class="mb-4">{{ project.description }}</p>
          <ul class="tags" :aria-label="t('common.technologies')">
            <li v-for="technology in project.technologies" :key="technology">
              <span class="tag is-primary is-light">{{ technology }}</span>
            </li>
          </ul>
          <RouterLink
            :to="{ name: 'project', params: { id: project.id } }"
            class="is-inline-flex is-align-items-center mt-5 has-text-weight-semibold"
            :aria-label="t('projects.read', { title: project.title })"
          >
            {{ t('projects.closer') }}
            <IconArrowUpRight :size="20" class="ml-2" aria-hidden="true" />
          </RouterLink>
        </article>
      </div>
    </div>
  </div>
</template>
