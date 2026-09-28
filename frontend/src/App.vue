<script setup>
import { onMounted, ref } from 'vue'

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
  <main>
    <header class="hero is-light is-medium">
      <div class="hero-body">
        <div class="container is-max-desktop">
          <p class="is-size-7 is-uppercase has-text-weight-bold mb-5">Janek / Developer</p>
          <h1 class="title is-1 is-size-2-mobile">Building things.<br />Learning along the way.</h1>
          <p class="is-size-5 mb-5">
            A PHP and Laravel developer exploring Java, Spring Boot, and the path
            from a local idea to a deployed application.
          </p>
          <a class="button is-primary" href="#projects">
            Explore my projects <span class="ml-2" aria-hidden="true">↓</span>
          </a>
        </div>
      </div>
    </header>

    <section id="projects" class="section" aria-labelledby="projects-heading" :aria-busy="loading">
      <div class="container is-max-desktop">
        <p class="is-size-7 is-uppercase has-text-weight-bold mb-3">Work in progress</p>
        <h2 id="projects-heading" class="title is-2">Projects</h2>

        <p v-if="loading" role="status">Loading projects…</p>
        <div v-else-if="error" role="alert" class="notification is-danger is-light">
          <p class="mb-4">{{ error }}</p>
          <button type="button" class="button is-danger is-outlined" @click="loadProjects">
            Try again
          </button>
        </div>
        <p v-else-if="projects.length === 0">New projects are on the way.</p>
        <div v-else class="columns is-multiline">
          <div v-for="project in projects" :key="project.id" class="column is-half-tablet">
            <article class="box">
              <h3 class="title is-4">{{ project.title }}</h3>
              <p class="mb-4">{{ project.description }}</p>
              <ul class="tags" aria-label="Technologies">
                <li v-for="technology in project.technologies" :key="technology">
                  <span class="tag is-primary is-light">{{ technology }}</span>
                </li>
              </ul>
            </article>
          </div>
        </div>
      </div>
    </section>
    <footer class="footer">
      <div class="container is-max-desktop is-size-7">Made with curiosity, Java, and Vue.</div>
    </footer>
  </main>
</template>
