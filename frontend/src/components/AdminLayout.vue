<script setup>
import { RouterLink, useRoute } from 'vue-router'
import { useI18n } from 'vue-i18n'
import {
  IconArrowUpRight,
  IconBriefcase,
  IconLock,
  IconLayoutDashboard,
  IconMessages,
  IconNotebook,
  IconPalette,
  IconSettings,
  IconTrophy,
} from '../icons.js'
import JanekWordmark from './JanekWordmark.vue'

const route = useRoute()
const { t, locale } = useI18n({ useScope: 'global' })
</script>

<template>
  <div class="admin-layout" :class="{ 'is-login': route.name === 'admin-login' }">
    <header class="admin-toolbar">
      <RouterLink
        :to="{ name: 'admin-projects' }"
        class="admin-brand"
        :aria-label="t('admin.panelTitle')"
      >
        <JanekWordmark />
        <span class="admin-brand-divider" aria-hidden="true"></span>
        <span class="admin-brand-label">{{ t('admin.cms') }}</span>
      </RouterLink>
      <div class="admin-toolbar-actions">
        <div class="language-switch" role="group" :aria-label="t('nav.language')">
          <button
            type="button"
            class="language-option"
            :class="{ 'is-active': locale === 'en' }"
            aria-label="English"
            :aria-pressed="locale === 'en'"
            @click="locale = 'en'"
          >
            <svg class="language-flag" viewBox="0 0 60 40" aria-hidden="true">
              <rect width="60" height="40" fill="#21468b" />
              <path d="M0 0 60 40M60 0 0 40" stroke="#fff" stroke-width="9" />
              <path d="M0 0 60 40M60 0 0 40" stroke="#cf142b" stroke-width="3" />
              <path d="M30 0v40M0 20h60" stroke="#fff" stroke-width="13" />
              <path d="M30 0v40M0 20h60" stroke="#cf142b" stroke-width="7" />
            </svg>
            EN
          </button>
          <button
            type="button"
            class="language-option"
            :class="{ 'is-active': locale === 'nl' }"
            aria-label="Nederlands"
            :aria-pressed="locale === 'nl'"
            @click="locale = 'nl'"
          >
            <svg class="language-flag" viewBox="0 0 60 40" aria-hidden="true">
              <rect width="60" height="40" fill="#21468b" />
              <rect width="60" height="26.667" fill="#fff" />
              <rect width="60" height="13.333" fill="#ae1c28" />
            </svg>
            NL
          </button>
        </div>
        <a href="/" target="_blank" rel="noopener" class="admin-visit-site"
          >{{ t('admin.visitSite') }}<IconArrowUpRight :size="17" aria-hidden="true"
        /></a>
      </div>
    </header>
    <div class="admin-workspace">
      <aside v-if="route.name !== 'admin-login'" class="admin-sidebar">
        <p class="admin-menu-label">
          <IconLayoutDashboard :size="16" aria-hidden="true" />{{ t('admin.workspace') }}
        </p>
        <nav :aria-label="t('admin.navigation')">
          <RouterLink
            :to="{ name: 'admin-settings' }"
            class="admin-menu-item"
            :class="{ 'is-active': route.name === 'admin-settings' }"
            :aria-current="route.name === 'admin-settings' ? 'page' : undefined"
            ><IconSettings :size="19" aria-hidden="true" />{{
              t('emailSettings.label')
            }}</RouterLink
          >
          <RouterLink
            :to="{ name: 'admin-statistics' }"
            class="admin-menu-item"
            :class="{ 'is-active': route.name === 'admin-statistics' }"
            :aria-current="route.name === 'admin-statistics' ? 'page' : undefined"
            ><IconLayoutDashboard :size="19" aria-hidden="true" />{{
              t('analytics.label')
            }}</RouterLink
          >
          <RouterLink
            :to="{ name: 'admin-jobs' }"
            class="admin-menu-item"
            :class="{ 'is-active': route.name === 'admin-jobs' }"
            :aria-current="route.name === 'admin-jobs' ? 'page' : undefined"
            ><IconLayoutDashboard :size="19" aria-hidden="true" />{{ t('jobs.label') }}</RouterLink
          >
          <RouterLink
            :to="{ name: 'admin-projects' }"
            class="admin-menu-item"
            :class="{ 'is-active': route.name === 'admin-projects' }"
            :aria-current="route.name === 'admin-projects' ? 'page' : undefined"
            ><IconBriefcase :size="19" aria-hidden="true" />{{ t('projects.label') }}</RouterLink
          >
          <RouterLink
            :to="{ name: 'admin-journal' }"
            class="admin-menu-item"
            :class="{ 'is-active': route.name === 'admin-journal' }"
            :aria-current="route.name === 'admin-journal' ? 'page' : undefined"
            ><IconNotebook :size="19" aria-hidden="true" />{{ t('journal.label') }}</RouterLink
          >
          <RouterLink
            :to="{ name: 'admin-guestbook' }"
            class="admin-menu-item"
            :class="{ 'is-active': route.name === 'admin-guestbook' }"
            :aria-current="route.name === 'admin-guestbook' ? 'page' : undefined"
            ><IconMessages :size="19" aria-hidden="true" />{{ t('guestbook.label') }}</RouterLink
          >
          <RouterLink
            :to="{ name: 'admin-canvas' }"
            class="admin-menu-item"
            :class="{ 'is-active': route.name === 'admin-canvas' }"
            :aria-current="route.name === 'admin-canvas' ? 'page' : undefined"
            ><IconPalette :size="19" aria-hidden="true" />{{ t('canvas.name') }}</RouterLink
          >
          <RouterLink
            :to="{ name: 'admin-scores' }"
            class="admin-menu-item"
            :class="{ 'is-active': route.name === 'admin-scores' }"
            :aria-current="route.name === 'admin-scores' ? 'page' : undefined"
            ><IconTrophy :size="19" aria-hidden="true" />{{ t('game.admin.heading') }}</RouterLink
          >
        </nav>
        <div class="admin-sidebar-note">
          <IconLock :size="16" aria-hidden="true" /><span>{{ t('admin.ownerOnly') }}</span>
        </div>
      </aside>
      <div class="admin-content"><slot /></div>
    </div>
  </div>
</template>
