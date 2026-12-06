<script setup>
import { useI18n } from 'vue-i18n'
import { RouterLink } from 'vue-router'
import { navigationStatus } from '../router'
import { preloadPublicPage } from '../public-pages'
import { IconChevronRight } from '../icons.js'

defineProps({
  item: { type: Object, required: true },
  selected: { type: Boolean, default: false },
  navigate: { type: Function, required: true },
})
const { t } = useI18n({ useScope: 'global' })
</script>

<template>
  <RouterLink v-slot="{ href, navigate: routerNavigate }" :to="{ name: item.name }" custom>
    <a
      :href="href"
      :class="{ 'is-selected': selected }"
      :aria-current="selected ? 'page' : undefined"
      :aria-disabled="navigationStatus.pending || undefined"
      @pointerenter="preloadPublicPage(item.name)"
      @focus="preloadPublicPage(item.name)"
      @pointerdown="preloadPublicPage(item.name)"
      @click="navigate($event, routerNavigate)"
    >
      <component :is="item.icon" :size="17" :stroke-width="1.7" aria-hidden="true" />
      <span>{{ t(item.label) }}</span>
      <IconChevronRight class="mobile-nav-arrow" :size="18" aria-hidden="true" />
    </a>
  </RouterLink>
</template>
