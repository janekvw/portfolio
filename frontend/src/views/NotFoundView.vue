<script setup>
import { useI18n } from 'vue-i18n'
import { RouterLink } from 'vue-router'

const { t } = useI18n({ useScope: 'global' })
</script>

<template>
  <main class="section">
    <div class="container is-max-desktop">
      <h1 class="title is-2">{{ t('notFound.heading') }}</h1>
      <p class="mb-5">{{ t('notFound.description') }}</p>
      <RouterLink to="/" class="button is-primary">{{ t('notFound.back') }}</RouterLink>
    </div>
  </main>
</template>
