<script setup>
import { useI18n } from 'vue-i18n'
import { RouterLink, useRoute } from 'vue-router'
import { onMounted, onUnmounted, ref } from 'vue'
import JanekWordmark from './JanekWordmark.vue'
import {
  IconUser,
  IconBriefcase,
  IconHome,
  IconMail,
  IconSun,
  IconMoon,
  IconNotebook,
} from '@tabler/icons-vue'

const { t, locale } = useI18n({ useScope: 'global' })

const header = ref(null)
const route = useRoute()
const navigation = [
  { label: 'nav.home', name: 'home', icon: IconHome },
  { label: 'nav.about', name: 'about', icon: IconUser },
  { label: 'nav.projects', name: 'projects', icon: IconBriefcase },
  { label: 'journal.label', name: 'journal', icon: IconNotebook },
  { label: 'nav.contact', name: 'contact', icon: IconMail },
]

function isSelected(item) {
  return (
    route.name === item.name ||
    (route.name === 'project' && item.name === 'projects') ||
    (route.name === 'journal-entry' && item.name === 'journal')
  )
}
let resizeObserver
const theme = ref(document.documentElement.dataset.theme)
const systemTheme = window.matchMedia('(prefers-color-scheme: dark)')
let hasThemeChoice = false
try {
  hasThemeChoice = ['light', 'dark'].includes(localStorage.getItem('site-theme'))
} catch {
  // Storage may be blocked; the selection still works for this visit.
}

function toggleTheme() {
  theme.value = theme.value === 'dark' ? 'light' : 'dark'
  document.documentElement.dataset.theme = theme.value
  hasThemeChoice = true
  try {
    localStorage.setItem('site-theme', theme.value)
  } catch {
    // Storage may be blocked; the selection still works for this visit.
  }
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
    document.documentElement.style.setProperty(
      '--site-header-height',
      `${header.value.offsetHeight}px`,
    )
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
      <RouterLink to="/" class="site-wordmark" :aria-label="t('nav.brand')">
        <JanekWordmark />
      </RouterLink>
      <nav :aria-label="t('nav.main')" class="header-nav">
        <RouterLink
          v-for="item in navigation"
          :key="item.name"
          :to="{ name: item.name }"
          :class="{ 'is-selected': isSelected(item) }"
          :aria-current="isSelected(item) ? 'page' : undefined"
        >
          <component :is="item.icon" :size="17" :stroke-width="1.7" aria-hidden="true" />
          {{ t(item.label) }}
        </RouterLink>
      </nav>
      <div class="header-controls is-flex is-align-items-center">
        <div class="language-switch" role="group" :aria-label="t('nav.language')">
          <button
            type="button"
            class="language-option"
            :class="{ 'is-active': locale === 'en' }"
            :aria-pressed="locale === 'en'"
            aria-label="English"
            title="English"
            lang="en"
            @click="locale = 'en'"
          >
            <svg class="language-flag" viewBox="0 0 60 40" aria-hidden="true" focusable="false">
              <rect width="60" height="40" fill="#21468b" />
              <path d="M0 0 60 40M60 0 0 40" stroke="#fff" stroke-width="9" />
              <path
                d="m0 0 30 20m30 20L30 20M60 0 30 20M0 40l30-20"
                stroke="#cf142b"
                stroke-width="3"
              />
              <path d="M30 0v40M0 20h60" stroke="#fff" stroke-width="13" />
              <path d="M30 0v40M0 20h60" stroke="#cf142b" stroke-width="7" />
            </svg>
            <span>EN</span>
          </button>
          <button
            type="button"
            class="language-option"
            :class="{ 'is-active': locale === 'nl' }"
            :aria-pressed="locale === 'nl'"
            aria-label="Nederlands"
            title="Nederlands"
            lang="nl"
            @click="locale = 'nl'"
          >
            <svg class="language-flag" viewBox="0 0 60 40" aria-hidden="true" focusable="false">
              <rect width="60" height="40" fill="#21468b" />
              <rect width="60" height="26.667" fill="#fff" />
              <rect width="60" height="13.333" fill="#ae1c28" />
            </svg>
            <span>NL</span>
          </button>
        </div>
        <button
          type="button"
          class="theme-toggle"
          :class="{ 'is-dark': theme === 'dark' }"
          :aria-label="t(theme === 'dark' ? 'nav.light' : 'nav.dark')"
          :title="t(theme === 'dark' ? 'nav.light' : 'nav.dark')"
          @click="toggleTheme"
        >
          <IconSun :size="17" aria-hidden="true" />
          <IconMoon :size="17" aria-hidden="true" />
        </button>
      </div>
    </div>
  </header>
</template>
