<script setup>
import { useI18n } from 'vue-i18n'
import { RouterView, useRoute } from 'vue-router'
import SiteHeader from './components/SiteHeader.vue'
import SiteFooter from './components/SiteFooter.vue'
import SiteChat from './components/SiteChat.vue'
import { defineAsyncComponent, nextTick, watch } from 'vue'
import { navigationStatus } from './router'
const AdminLayout = defineAsyncComponent(() => import('./components/AdminLayout.vue'))

const { t } = useI18n({ useScope: 'global' })
const route = useRoute()
function reloadPage() {
  window.location.reload()
}
// Retro styling applies to public pages only. index.html sets it before the first paint.
watch(
  () => Boolean(route.meta.admin),
  (admin) => document.documentElement.classList.toggle('is-retro', !admin),
)
watch(
  () => route.path,
  async () => {
    await nextTick()
    document.getElementById('main-content')?.focus({ preventScroll: true })
  },
)
</script>

<template>
  <a href="#main-content" class="skip-link">{{ t('common.skip') }}</a>
  <SiteHeader v-if="!route.meta.admin" />
  <div v-if="navigationStatus.pending" class="navigation-feedback" role="status">
    <span class="navigation-spinner" aria-hidden="true"></span>
    {{ t('nav.loading') }}
  </div>
  <div v-else-if="navigationStatus.error" class="navigation-feedback navigation-error" role="alert">
    <span>{{ t('nav.loadError') }}</span>
    <button type="button" class="button is-small" @click="reloadPage">{{ t('nav.reload') }}</button>
    <button type="button" class="button is-small is-text" @click="navigationStatus.error = false">
      {{ t('nav.dismiss') }}
    </button>
  </div>
  <component :is="route.meta.admin ? AdminLayout : 'div'" class="app-content">
    <div id="main-content" tabindex="-1">
      <RouterView v-slot="{ Component, route: viewRoute }">
        <component :is="Component" :key="viewRoute.path" />
      </RouterView>
    </div>
  </component>
  <SiteFooter v-if="!route.meta.admin" />
  <SiteChat v-if="!route.meta.admin" />
</template>
