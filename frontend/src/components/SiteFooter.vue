<script setup>
import { RouterLink } from 'vue-router'
import { IconBrandLinkedin, IconMail } from '@tabler/icons-vue'

const year = new Date().getFullYear()
</script>

<template>
  <footer id="contact" class="footer site-footer">
    <div class="container is-max-desktop">
      <div class="columns is-vcentered">
        <div class="column is-two-thirds">
          <p class="eyebrow mb-4">A little corner of the internet</p>
          <p class="title is-2">Always building.<br />Always curious.</p>
        </div>
        <div class="column">
          <nav aria-label="Footer navigation" class="is-flex is-flex-direction-column is-align-items-flex-start">
            <RouterLink :to="{ name: 'home', hash: '#about' }" class="py-2">Get to know me</RouterLink>
            <RouterLink :to="{ name: 'home', hash: '#projects' }" class="py-2">Explore my work</RouterLink>
            <RouterLink :to="{ name: 'home', hash: '#now' }" class="py-2">What I'm learning</RouterLink>
          </nav>
        </div>
      </div>
      <section class="mt-5" aria-labelledby="contact-heading">
        <h2 id="contact-heading" class="title is-4">Let's connect.</h2>
        <p class="mb-3">Contact details are coming soon.</p>
        <ul class="is-flex is-flex-wrap-wrap contact-placeholders" aria-label="Planned contact channels">
          <li>
            <span class="tag is-light is-medium">
              <IconMail :size="20" class="mr-2" aria-hidden="true" />
              Email · coming soon
            </span>
          </li>
          <li>
            <span class="tag is-light is-medium">
              <IconBrandLinkedin :size="20" class="mr-2" aria-hidden="true" />
              LinkedIn · coming soon
            </span>
          </li>
        </ul>
      </section>
      <div class="footer-note mt-6 pt-5 is-flex is-justify-content-space-between is-flex-wrap-wrap">
        <small>© {{ year }} Janek</small>
        <small>A personal site, made with care.</small>
      </div>
    </div>
  </footer>
</template>
