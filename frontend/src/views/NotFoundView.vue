<script setup>
import { onMounted, onUnmounted, ref } from 'vue'
import { useI18n } from 'vue-i18n'
import { RouterLink, useRoute } from 'vue-router'
import WolfSprite from '../components/WolfSprite.vue'
import { openSiteSearch } from '../site-search'

const { t } = useI18n({ useScope: 'global' })
const route = useRoute()
// The arcade countdown is decoration: it never redirects, and it stays still for reduced motion.
const countdown = ref(9)
let timer

onMounted(() => {
  if (window.matchMedia('(prefers-reduced-motion: reduce)').matches) return
  timer = setInterval(() => {
    countdown.value -= 1
    if (countdown.value === 0) clearInterval(timer)
  }, 1000)
})
onUnmounted(() => clearInterval(timer))
</script>

<template>
  <main class="section">
    <div class="container is-max-desktop">
      <div class="columns is-vcentered is-variable is-8-tablet">
        <div class="column is-narrow">
          <WolfSprite frame="sit" class="not-found-wolf" />
        </div>
        <div class="column">
          <h1 class="game-over">
            <span class="game-over-title">{{ t('notFound.heading') }}</span>
            <span class="game-over-subtitle">{{ t('notFound.subtitle') }}</span>
          </h1>
          <div class="pixel-dialog">
            <p class="pixel-dialog-text">
              {{ t('notFound.description', { path: route.path }) }}
            </p>
            <p class="continue-prompt">
              {{ t('notFound.continue') }}
              <span class="continue-count" aria-hidden="true">{{ countdown }}</span>
            </p>
            <div class="pixel-dialog-choices">
              <RouterLink to="/" class="button is-primary px-cursor">{{
                t('notFound.back')
              }}</RouterLink>
              <button type="button" class="button px-cursor" @click="openSiteSearch">
                {{ t('notFound.search') }}
              </button>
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
.game-over {
  display: grid;
  gap: 0.5rem;
  margin-bottom: 2.5rem;
}
.game-over-title {
  color: var(--px-berry, var(--site-accent));
  font-size: clamp(3rem, 9vw, 5.5rem);
  line-height: 0.9;
  letter-spacing: 0.04em;
  text-transform: uppercase;
  text-shadow: var(--px, 4px) var(--px, 4px) 0 var(--px-shadow, #0003);
}
.game-over-subtitle {
  color: var(--px-muted, var(--site-muted));
  font-size: 1.35rem;
}
.continue-prompt {
  margin-top: 1rem;
  font-size: 1.25rem;
}
.continue-count {
  display: inline-block;
  min-width: 1.5ch;
  margin-inline-start: 0.5rem;
  color: var(--px-ember, var(--site-accent));
}
</style>
