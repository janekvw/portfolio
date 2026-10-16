<script setup>
import { onMounted, ref } from 'vue'
import { useI18n } from 'vue-i18n'
import { IconExternalLink } from '@tabler/icons-vue'
import { adminRequest, adminErrorKey } from '../admin-api'

const { t } = useI18n()
const dashboard = ref(null)
const error = ref('')
onMounted(async () => {
  try {
    dashboard.value = await adminRequest('jobs/dashboard')
  } catch (failure) {
    error.value = adminErrorKey(failure)
  }
})
</script>

<template>
  <main class="section">
    <div class="container is-max-desktop">
      <h1 class="title is-2">{{ t('jobs.heading') }}</h1>
      <p class="mb-5">{{ t('jobs.description') }}</p>
      <p v-if="error" role="alert" class="notification is-danger is-light">{{ t(error) }}</p>
      <p v-else-if="!dashboard" role="status">{{ t('jobs.loading') }}</p>
      <div v-else class="box">
        <h2 class="title is-4">JobRunr</h2>
        <p class="mb-4">{{ t('jobs.dashboardDescription') }}</p>
        <template v-if="dashboard.enabled">
          <a
            :href="dashboard.url"
            class="button is-primary"
            target="_blank"
            rel="noopener noreferrer"
          >
            <span>{{ t('jobs.openDashboard') }}</span>
            <span class="icon"><IconExternalLink :size="18" aria-hidden="true" /></span>
          </a>
          <p class="help mt-3">{{ t('jobs.dashboardLogin') }}</p>
        </template>
        <p v-else role="status">{{ t('jobs.dashboardDisabled') }}</p>
      </div>
    </div>
  </main>
</template>
