<script setup>
import { useI18n } from 'vue-i18n'
import { RouterView, useRoute } from 'vue-router'
import SiteHeader from './components/SiteHeader.vue'
import SiteFooter from './components/SiteFooter.vue'
import { defineAsyncComponent } from 'vue'
const AdminLayout = defineAsyncComponent(() => import('./components/AdminLayout.vue'))

const { t } = useI18n({ useScope: 'global' })
const route = useRoute()
</script>

<template>
  <a href="#main-content" class="skip-link">{{ t('common.skip') }}</a>
  <SiteHeader v-if="!route.meta.admin" />
  <component :is="route.meta.admin ? AdminLayout : 'div'" class="app-content">
    <div id="main-content" tabindex="-1">
      <RouterView v-slot="{ Component, route: viewRoute }">
        <Transition name="page">
          <component :is="Component" :key="viewRoute.path" />
        </Transition>
      </RouterView>
    </div>
  </component>
  <SiteFooter v-if="!route.meta.admin" />
</template>
