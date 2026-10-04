<script setup>
import { useI18n } from 'vue-i18n'
import { RouterView } from 'vue-router'
import SiteHeader from './components/SiteHeader.vue'
import SiteFooter from './components/SiteFooter.vue'

const { t } = useI18n({ useScope: 'global' })
</script>

<template>
  <a href="#main-content" class="skip-link">{{ t('common.skip') }}</a>
  <SiteHeader />
  <div id="main-content" tabindex="-1">
    <RouterView v-slot="{ Component, route }">
      <Transition name="page">
        <component :is="Component" :key="route.path" />
      </Transition>
    </RouterView>
  </div>
  <SiteFooter />
</template>
