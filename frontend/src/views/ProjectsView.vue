<script setup>
import { useI18n } from 'vue-i18n'
import ProjectList from '../components/ProjectList.vue'

const { t } = useI18n({ useScope: 'global' })
</script>

<template>
  <main class="section">
    <div class="container is-max-desktop">
      <p class="eyebrow mb-4">{{ t('projects.label') }}</p>
      <h1 class="title is-1">{{ t('projects.heading') }}</h1>
      <p class="is-size-5 mb-6">{{ t('projects.description') }}</p>
      <ProjectList eager-first />
    </div>
  </main>
</template>
