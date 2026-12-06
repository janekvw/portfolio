<script setup>
import { useI18n } from 'vue-i18n'
import { RouterLink } from 'vue-router'
import WolfSprite from '../components/WolfSprite.vue'

const { t } = useI18n({ useScope: 'global' })
</script>

<template>
  <main class="section">
    <div class="container is-max-desktop">
      <div class="columns is-vcentered is-variable is-8">
        <div class="column is-narrow">
          <WolfSprite frame="sit" class="not-found-wolf" />
        </div>
        <div class="column">
          <h1 class="title is-1">{{ t('notFound.heading') }}</h1>
          <div class="pixel-dialog">
            <p class="pixel-dialog-text">{{ t('notFound.description') }}</p>
            <div class="pixel-dialog-choices">
              <RouterLink to="/" class="button is-primary px-cursor">{{
                t('notFound.back')
              }}</RouterLink>
            </div>
          </div>
        </div>
      </div>
    </div>
  </main>
</template>

<style scoped>
/* The wolf at whole-pixel size (24 sprite pixels at 6x), looking at the dead end. */
.not-found-wolf {
  width: 144px;
  height: 144px;
  margin-inline: auto;
}
</style>
