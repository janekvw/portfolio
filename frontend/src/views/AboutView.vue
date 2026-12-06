<script setup>
import { useI18n } from 'vue-i18n'
import { RouterLink } from 'vue-router'
import { IconArrowUpRight } from '../icons.js'

const { t } = useI18n({ useScope: 'global' })
</script>

<template>
  <main class="section">
    <div class="container is-max-desktop">
      <p class="eyebrow mb-4">{{ t('about.label') }}</p>
      <h1 class="title is-1">{{ t('about.heading') }}</h1>
      <div class="pixel-dialog mt-6">
        <p class="pixel-dialog-speaker" aria-hidden="true">Janek</p>
        <p class="pixel-dialog-text">{{ t('about.intro') }}</p>
      </div>
      <div class="columns is-variable is-8-widescreen mt-6">
        <div class="column is-two-thirds content is-medium">
          <h2 class="title is-3">{{ t('about.foundationHeading') }}</h2>
          <p>{{ t('about.foundation') }}</p>
          <h2 class="title is-3">{{ t('about.workHeading') }}</h2>
          <p>{{ t('about.work') }}</p>
          <RouterLink :to="{ name: 'projects' }" class="button is-primary"
            >{{ t('common.work') }} <IconArrowUpRight :size="20" class="ml-2" aria-hidden="true"
          /></RouterLink>
        </div>
        <aside class="column">
          <div class="pixel-panel">
            <h2 class="eyebrow mb-4">{{ t('common.territory') }}</h2>
            <div class="tags">
              <span
                v-for="skill in ['PHP', 'Laravel', 'REST APIs', 'SQL', 'Redis', 'GitLab CI/CD']"
                :key="skill"
                class="tag is-light"
                >{{ skill }}</span
              >
            </div>
          </div>
        </aside>
      </div>
    </div>
  </main>
</template>
