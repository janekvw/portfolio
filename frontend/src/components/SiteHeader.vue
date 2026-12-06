<script setup>
import { useI18n } from 'vue-i18n'
import { RouterLink, useRoute } from 'vue-router'
import { onMounted, onUnmounted, ref, watch } from 'vue'
import JanekWordmark from './JanekWordmark.vue'
import SiteSearch from './SiteSearch.vue'
import { trackHeaderViewport } from '../header-viewport'
import { navigationStatus } from '../router'
import { navigateFromHeader } from '../navigation'
import { preloadPublicPage } from '../public-pages'
import {
  IconUser,
  IconBriefcase,
  IconHome,
  IconMail,
  IconSun,
  IconMoon,
  IconDeviceTvOld,
  IconNotebook,
  IconMenu2,
  IconX,
  IconChevronRight,
} from '../icons.js'

const { t, locale } = useI18n({ useScope: 'global' })

const header = ref(null)
const route = useRoute()
const menuOpen = ref(false)
const menuButton = ref(null)
function closeMenuWithEscape() {
  if (!menuOpen.value) return
  menuOpen.value = false
  menuButton.value?.focus()
}
function handleKeydown(event) {
  if (event.key === 'Escape' && menuOpen.value) {
    event.preventDefault()
    closeMenuWithEscape()
  }
}
function closeMenuOutside(event) {
  if (menuOpen.value && !header.value?.contains(event.target)) menuOpen.value = false
}
function closeMenuAfterTab(event) {
  // Touch browsers may temporarily move focus outside before delivering click.
  // Only keyboard Tab should dismiss the disclosure because focus left it.
  if (event.key === 'Tab') closeMenuOutside({ target: document.activeElement })
}
function navigate(event, routerNavigate) {
  return navigateFromHeader(
    event,
    routerNavigate,
    () => {
      menuOpen.value = false
    },
    navigationStatus,
  )
}
watch(
  () => route.fullPath,
  () => {
    menuOpen.value = false
  },
)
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
let stopTrackingViewport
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

// The CRT screen effect is on by default; index.html applies a saved "off" before paint.
const crt = ref(document.documentElement.dataset.crt !== 'off')
function toggleCrt() {
  crt.value = !crt.value
  if (crt.value) delete document.documentElement.dataset.crt
  else document.documentElement.dataset.crt = 'off'
  try {
    localStorage.setItem('site-crt', crt.value ? 'on' : 'off')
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
  stopTrackingViewport = trackHeaderViewport(header.value, window.visualViewport)
  document.addEventListener('keydown', handleKeydown)
  document.addEventListener('click', closeMenuOutside)
  document.addEventListener('keyup', closeMenuAfterTab)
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
  stopTrackingViewport?.()
  document.removeEventListener('keydown', handleKeydown)
  document.removeEventListener('click', closeMenuOutside)
  document.removeEventListener('keyup', closeMenuAfterTab)
  systemTheme.removeEventListener('change', followSystemTheme)
  resizeObserver?.disconnect()
  document.documentElement.style.removeProperty('--site-header-height')
})
</script>

<template>
  <header ref="header" class="site-header" :class="{ 'is-menu-open': menuOpen }">
    <div class="container is-max-widescreen header-layout">
      <RouterLink v-slot="{ href, navigate: routerNavigate }" to="/" custom>
        <a
          :href="href"
          class="site-wordmark"
          :aria-label="t('nav.brand')"
          :aria-disabled="navigationStatus.pending || undefined"
          @click="navigate($event, routerNavigate)"
        >
          <JanekWordmark />
          <!-- Uses the wordmark's coordinates: textLength spans the letters from J to K. -->
          <svg class="site-surname" viewBox="0 0 222 22" aria-hidden="true" focusable="false">
            <text x="4" y="18" textLength="216" lengthAdjust="spacing">van Wolfswinkel</text>
          </svg>
        </a>
      </RouterLink>
      <button
        ref="menuButton"
        type="button"
        class="button menu-toggle"
        :aria-expanded="menuOpen"
        :aria-label="t(menuOpen ? 'nav.closeMenu' : 'nav.menu')"
        aria-controls="site-menu-panel"
        @click.stop="menuOpen = !menuOpen"
      >
        <span class="menu-toggle-icon" aria-hidden="true">
          <IconMenu2 v-show="!menuOpen" :size="20" />
          <IconX v-show="menuOpen" :size="20" />
        </span>
        <span>{{ t('nav.menu') }}</span>
      </button>
      <div id="site-menu-panel" class="header-panel">
        <p class="mobile-menu-label">{{ t('nav.main') }}</p>
        <nav id="site-navigation" :aria-label="t('nav.main')" class="header-nav">
          <RouterLink
            v-for="item in navigation"
            v-slot="{ href, navigate: routerNavigate }"
            :key="item.name"
            :to="{ name: item.name }"
            custom
          >
            <a
              :href="href"
              :class="{ 'is-selected': isSelected(item) }"
              :aria-current="isSelected(item) ? 'page' : undefined"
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
        </nav>
        <div id="site-controls" class="header-controls is-align-items-center">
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
            class="crt-toggle"
            :aria-pressed="crt"
            :aria-label="t('nav.crt')"
            :title="t('nav.crt')"
            @click="toggleCrt"
          >
            <IconDeviceTvOld :size="20" aria-hidden="true" />
          </button>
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
      <SiteSearch />
    </div>
  </header>
</template>
