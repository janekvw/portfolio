<script setup>
import { RouterLink, useRoute } from 'vue-router'
import { onMounted, onUnmounted, ref } from 'vue'
import { IconUser, IconBriefcase, IconSparkles, IconMail, IconSun, IconMoon } from '@tabler/icons-vue'

const header = ref(null)
const route = useRoute()
const navigation = [
  { label: 'About', hash: '#about', icon: IconUser },
  { label: 'Work', hash: '#projects', icon: IconBriefcase },
  { label: 'Now', hash: '#now', icon: IconSparkles },
  { label: 'Contact', hash: '#contact', icon: IconMail },
]

function isSelected(item) {
  if (route.hash === '#contact') return item.hash === '#contact'
  if (route.name === 'project') return item.hash === '#projects'
  return route.name === 'home' && route.hash === item.hash
}
let resizeObserver
const theme = ref(document.documentElement.dataset.theme)
const systemTheme = window.matchMedia('(prefers-color-scheme: dark)')
let hasThemeChoice = false
try { hasThemeChoice = ['light', 'dark'].includes(localStorage.getItem('site-theme')) } catch {}

function toggleTheme() {
  theme.value = theme.value === 'dark' ? 'light' : 'dark'
  document.documentElement.dataset.theme = theme.value
  hasThemeChoice = true
  try { localStorage.setItem('site-theme', theme.value) } catch {}
}

function followSystemTheme(event) {
  if (hasThemeChoice) return
  theme.value = event.matches ? 'dark' : 'light'
  document.documentElement.dataset.theme = theme.value
}

onMounted(() => {
  systemTheme.addEventListener('change', followSystemTheme)
  // Keep anchor offsets accurate when navigation wraps on smaller screens.
  resizeObserver = new ResizeObserver(() => {
    document.documentElement.style.setProperty('--site-header-height', `${header.value.offsetHeight}px`)
  })
  resizeObserver.observe(header.value)
})

onUnmounted(() => {
  systemTheme.removeEventListener('change', followSystemTheme)
  resizeObserver?.disconnect()
  document.documentElement.style.removeProperty('--site-header-height')
})
</script>

<template>
  <header ref="header" class="site-header px-5 py-4">
    <div class="container is-max-desktop header-layout">
      <RouterLink to="/" class="site-wordmark" aria-label="Janek — home">janek<span aria-hidden="true">.</span></RouterLink>
      <nav aria-label="Main navigation" class="header-nav">
        <RouterLink
          v-for="item in navigation"
          :key="item.hash"
          :to="item.hash === '#contact' ? { hash: item.hash } : { name: 'home', hash: item.hash }"
          :class="{ 'is-selected': isSelected(item) }"
          :aria-current="isSelected(item) ? 'location' : undefined"
        >
          <component :is="item.icon" :size="17" :stroke-width="1.7" aria-hidden="true" />
          {{ item.label }}
        </RouterLink>
      </nav>
        <button
          type="button"
          class="theme-toggle"
          :class="{ 'is-dark': theme === 'dark' }"
          :aria-label="theme === 'dark' ? 'Switch to light mode' : 'Switch to dark mode'"
          :title="theme === 'dark' ? 'Switch to light mode' : 'Switch to dark mode'"
          @click="toggleTheme"
        >
          <IconSun :size="17" aria-hidden="true" />
          <IconMoon :size="17" aria-hidden="true" />
        </button>
    </div>
  </header>
</template>
