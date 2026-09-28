<script setup>
import { onMounted, ref } from 'vue'
import { RouterLink } from 'vue-router'
import { IconArrowDown, IconArrowUpRight } from '@tabler/icons-vue'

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
    <header class="hero home-hero">
      <div class="hero-body">
        <div class="container is-max-desktop">
          <div class="columns is-vcentered is-variable is-8">
            <div class="column is-two-thirds">
              <p class="eyebrow hero-intro mb-5"><span class="status-dot" aria-hidden="true"></span> Janek / Developer &amp; curious human</p>
              <h1 class="title hero-title">Thoughtful<br />code.<br /><span class="creative-accent">Curious mind.</span></h1>
              <p class="is-size-5 mb-5">
                I build for the web with PHP and Laravel. Here, I share my work
                and explore what comes next.
              </p>
              <div class="buttons">
                <a class="button is-primary" href="#about">A little about me <IconArrowDown :size="20" class="ml-3" aria-hidden="true" /></a>
                <a class="button is-text" href="#projects">Explore my work</a>
              </div>
            </div>
            <div class="column">
              <div class="identity-art" aria-hidden="true">
                <span class="identity-orbit"></span>
                <span class="identity-orbit identity-orbit-secondary"></span>
                <span class="identity-letter">j.</span>
                <span class="identity-caption">Always a work in progress <span>↗</span></span>
              </div>
            </div>
          </div>
        </div>
      </div>
    </header>

    <section id="about" class="section section-divider" aria-labelledby="about-heading">
      <div class="container is-max-desktop">
        <div class="columns is-variable is-8">
          <div class="column is-one-third">
            <p class="eyebrow mb-3">01 / About</p>
            <h2 id="about-heading" class="title is-2">The person<br />behind the code.</h2>
          </div>
          <div class="column content is-medium">
            <p>I'm an experienced PHP and Laravel developer who enjoys understanding how the pieces fit together—from an API request to the infrastructure that keeps it running.</p>
            <p>Now I'm exploring Java, Spring Boot, and Vue, building on that experience while learning a new way of working. This site is part of that journey.</p>
            <p class="eyebrow mt-5 mb-3">My familiar territory</p>
            <div class="tags">
              <span v-for="skill in ['PHP', 'Laravel', 'REST APIs', 'SQL', 'Redis', 'GitLab CI/CD']" :key="skill" class="tag is-light">{{ skill }}</span>
            </div>
          </div>
        </div>
      </div>
    </section>

    <section id="projects" class="section section-divider" aria-labelledby="projects-heading" :aria-busy="loading">
      <div class="container is-max-desktop">
        <p class="eyebrow mb-3">02 / Work</p>
        <h2 id="projects-heading" class="title is-2">On my workbench.</h2>
        <p class="mb-6">A closer look at what I'm building, and what I'm learning along the way.</p>

        <p v-if="loading" role="status">Loading projects…</p>
        <div v-else-if="error" role="alert" class="notification is-danger is-light">
          <p class="mb-4">{{ error }}</p>
          <button type="button" class="button is-danger is-outlined" @click="loadProjects">
            Try again
          </button>
        </div>
        <p v-else-if="projects.length === 0">New projects are on the way.</p>
        <div v-else class="columns is-multiline">
          <div v-for="project in projects" :key="project.id" :class="['column', projects.length === 1 ? 'is-full' : 'is-half-tablet']">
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
    </section>
    <section id="now" class="section section-divider" aria-labelledby="now-heading">
      <div class="container is-max-desktop">
        <p class="eyebrow mb-3">03 / Now</p>
        <h2 id="now-heading" class="title is-2">Following my curiosity.</h2>
        <p class="mb-6">The ideas and tools I'm making room for right now.</p>
        <div class="columns is-variable is-6 now-grid">
          <div class="column">
            <p class="eyebrow mb-3">Learning</p>
            <h3 class="title is-4">A different backend perspective.</h3>
            <p>Exploring Java and Spring Boot, and connecting familiar Laravel concepts to a new ecosystem.</p>
          </div>
          <div class="column">
            <p class="eyebrow mb-3">Building</p>
            <h3 class="title is-4">A place that feels like me.</h3>
            <p>Turning this website into a home for my work, with Vue, thoughtful details, and room to grow.</p>
          </div>
          <div class="column">
            <p class="eyebrow mb-3">Up next</p>
            <h3 class="title is-4">Beyond localhost.</h3>
            <p>Understanding the path to production with Docker and Azure, then describing that infrastructure with Terraform.</p>
          </div>
        </div>
      </div>
    </section>
  </main>
</template>
