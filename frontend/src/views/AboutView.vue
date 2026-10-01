<script setup>
import { RouterLink } from 'vue-router'
import { IconArrowUpRight } from '@tabler/icons-vue'
</script>

<template>
  <main class="section">
    <div class="container is-max-desktop">
      <p class="eyebrow mb-4">About me</p>
      <h1 class="title is-1">The person behind the code.</h1>
      <div class="columns is-variable is-8 mt-5">
        <div class="column is-two-thirds content is-medium">
          <p>I'm Janek, an experienced PHP and Laravel developer. I enjoy understanding how the pieces fit together, from the request entering an application to the infrastructure that keeps it running.</p>
          <h2 class="title is-3">A familiar foundation.</h2>
          <p>My background includes MVC applications, REST APIs, relational databases, queues, Redis, and GitLab CI/CD. Laravel is where much of that experience comes together.</p>
          <h2 class="title is-3">Behind the work.</h2>
          <p>This site brings my work and interests together. Alongside the finished projects, I share the thinking behind them: the problem, the approach, and the details that made a difference.</p>
          <RouterLink :to="{ name: 'projects' }" class="button is-primary">Explore my work <IconArrowUpRight :size="20" class="ml-2" aria-hidden="true" /></RouterLink>
        </div>
        <aside class="column">
          <p class="eyebrow mb-4">My familiar territory</p>
          <div class="tags">
            <span v-for="skill in ['PHP', 'Laravel', 'REST APIs', 'SQL', 'Redis', 'GitLab CI/CD']" :key="skill" class="tag is-light">{{ skill }}</span>
          </div>
        </aside>
      </div>
    </div>
  </main>
</template>
