<script setup>
import { RouterView } from 'vue-router'
import SiteHeader from './components/SiteHeader.vue'
import SiteFooter from './components/SiteFooter.vue'
</script>

<template>
  <a href="#main-content" class="skip-link">Skip to content</a>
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
