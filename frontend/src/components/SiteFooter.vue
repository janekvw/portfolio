<script setup>
import { useI18n } from 'vue-i18n'
import { RouterLink } from 'vue-router'
import { IconBrandLinkedin, IconMail } from '../icons.js'

const { t } = useI18n({ useScope: 'global' })

const year = new Date().getFullYear()
</script>

<template>
  <footer id="contact" class="footer site-footer">
    <div class="container is-max-desktop">
      <div class="columns is-vcentered">
        <div class="column is-two-thirds">
          <p class="eyebrow mb-4">{{ t('footer.corner') }}</p>
          <p class="title is-2">{{ t('footer.building') }}<br />{{ t('footer.curious') }}</p>
        </div>
        <div class="column">
          <nav
            :aria-label="t('footer.navigation')"
            class="is-flex is-flex-direction-column is-align-items-flex-start"
          >
            <RouterLink :to="{ name: 'about' }" class="py-2">{{ t('footer.about') }}</RouterLink>
            <RouterLink :to="{ name: 'projects' }" class="py-2">{{ t('common.work') }}</RouterLink>
            <RouterLink :to="{ name: 'journal' }" class="py-2">{{ t('journal.visit') }}</RouterLink>
            <RouterLink :to="{ name: 'guestbook' }" class="py-2">{{
              t('guestbook.visit')
            }}</RouterLink>
            <RouterLink :to="{ name: 'arcade' }" class="py-2">{{ t('arcade.visit') }}</RouterLink>
            <RouterLink :to="{ name: 'contact' }" class="py-2">{{
              t('footer.contact')
            }}</RouterLink>
          </nav>
        </div>
      </div>
      <section class="mt-5" aria-labelledby="contact-heading">
        <h2 id="contact-heading" class="title is-4">{{ t('footer.connect') }}</h2>
        <p class="mb-3">{{ t('footer.details') }}</p>
        <ul
          class="is-flex is-flex-wrap-wrap contact-placeholders"
          :aria-label="t('footer.channels')"
        >
          <li>
            <span class="tag is-light is-medium">
              <IconMail :size="20" class="mr-2" aria-hidden="true" />
              {{ t('common.emailSoon') }}
            </span>
          </li>
          <li>
            <span class="tag is-light is-medium">
              <IconBrandLinkedin :size="20" class="mr-2" aria-hidden="true" />
              {{ t('common.linkedinSoon') }}
            </span>
          </li>
        </ul>
      </section>
      <div class="footer-note mt-6 pt-5 is-flex is-justify-content-space-between is-flex-wrap-wrap">
        <small>© {{ year }} Janek</small>
        <small>{{ t('footer.note') }}</small>
      </div>
    </div>
  </footer>
</template>
