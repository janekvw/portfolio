<script setup>
import { useI18n } from 'vue-i18n'
import { expertise } from '../expertise.js'
import { RouterLink } from 'vue-router'
import { IconArrowUpRight, IconPrinter } from '../icons.js'

const { t } = useI18n({ useScope: 'global' })
// Paper cannot link back, so the printed page names where it came from.
const address = `${window.location.origin}/about`

function print() {
  window.print()
}
</script>

<template>
  <main class="section">
    <div class="container is-max-desktop">
      <p class="eyebrow mb-4">{{ t('about.label') }}</p>
      <h1 class="title is-1">{{ t('about.heading') }}</h1>
      <p class="print-only">{{ t('about.printSource', { address }) }}</p>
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
          <div class="buttons">
            <RouterLink :to="{ name: 'projects' }" class="button is-primary"
              >{{ t('common.work') }} <IconArrowUpRight :size="20" class="ml-2" aria-hidden="true"
            /></RouterLink>
            <button type="button" class="button" @click="print">
              <IconPrinter :size="20" class="mr-2" aria-hidden="true" />
              {{ t('about.print') }}
            </button>
          </div>
        </div>
        <aside class="column">
          <div class="pixel-panel">
            <h2 class="eyebrow mb-4">{{ t('common.territory') }}</h2>
            <div class="tags">
              <span v-for="area in expertise" :key="area" class="tag is-light">{{
                t(`common.expertise.${area}`)
              }}</span>
            </div>
          </div>
        </aside>
      </div>
    </div>
  </main>
</template>
