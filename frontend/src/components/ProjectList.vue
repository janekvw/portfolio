<script setup>
import { onMounted, ref } from 'vue'
import { RouterLink } from 'vue-router'
import { IconArrowUpRight } from '@tabler/icons-vue'

const props = defineProps({ limit: { type: Number, default: 0 } })
const projects = ref([])
const loading = ref(true)
const error = ref('')

async function loadProjects() {
  loading.value = true
  error.value = ''

  try {
    const response = await fetch('/api/projects')
    if (!response.ok) throw new Error(`Request failed: ${response.status}`)
    projects.value = await response.json()
  } catch {
    error.value = 'Projects could not be loaded. Please try again.'
  } finally {
    loading.value = false
  }
}

onMounted(loadProjects)
</script>

<template>
  <div :aria-busy="loading">
        <p v-if="loading" role="status">Loading projects…</p>
        <div v-else-if="error" role="alert" class="notification is-danger is-light">
          <p class="mb-4">{{ error }}</p>
          <button type="button" class="button is-danger is-outlined" @click="loadProjects">
            Try again
          </button>
        </div>
        <p v-else-if="projects.length === 0">New projects are on the way.</p>
        <div v-else class="columns is-multiline">
          <div v-for="project in (props.limit ? projects.slice(0, props.limit) : projects)" :key="project.id" :class="['column', projects.length === 1 ? 'is-full' : 'is-half-tablet']">
            <article class="box work-card">
              <h3 class="title is-4">
                <RouterLink :to="{ name: 'project', params: { id: project.id } }">
                  {{ project.title }}
                </RouterLink>
              </h3>
              <p class="mb-4">{{ project.description }}</p>
              <ul class="tags" aria-label="Technologies">
                <li v-for="technology in project.technologies" :key="technology">
                  <span class="tag is-primary is-light">{{ technology }}</span>
                </li>
              </ul>
              <RouterLink :to="{ name: 'project', params: { id: project.id } }" class="is-inline-flex is-align-items-center mt-5 has-text-weight-semibold" :aria-label="`Read about ${project.title}`">
                Take a closer look <IconArrowUpRight :size="20" class="ml-2" aria-hidden="true" />
              </RouterLink>
            </article>
          </div>
        </div>
  </div>
</template>
