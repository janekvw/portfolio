<script setup>
import { useI18n } from 'vue-i18n'
import { onMounted, onUnmounted, ref } from 'vue'
import { RouterLink } from 'vue-router'
import { IconArrowDown, IconArrowUpRight } from '../icons.js'
import ProjectList from '../components/ProjectList.vue'
import WolfArtwork from '../components/WolfArtwork.vue'
import Starfield from '../components/Starfield.vue'

const { t } = useI18n({ useScope: 'global' })

const homepage = ref(null)
let revealObserver
let motionPreference

function revealAll() {
  revealObserver?.disconnect()
  homepage.value?.querySelectorAll('.scroll-reveal').forEach((element) => {
    element.classList.remove('scroll-reveal')
  })
}

onMounted(() => {
  motionPreference = window.matchMedia('(prefers-reduced-motion: reduce)')
  if (motionPreference.matches) return
  motionPreference.addEventListener('change', revealAll)
  revealObserver = new IntersectionObserver(
    (entries) => {
      entries.forEach((entry) => {
        if (!entry.isIntersecting) return
        entry.target.classList.add('is-revealed')
        revealObserver.unobserve(entry.target)
      })
    },
    { threshold: 0, rootMargin: '0px 0px -100px 0px' },
  )

  // Keep content already on screen visible, including restored scroll positions.
  homepage.value.querySelectorAll('section > .container').forEach((element) => {
    if (element.getBoundingClientRect().top < window.innerHeight) return
    element.classList.add('scroll-reveal')
    revealObserver.observe(element)
  })
})

onUnmounted(() => {
  revealObserver?.disconnect()
  motionPreference?.removeEventListener('change', revealAll)
})
</script>

<template>
  <main ref="homepage" class="home-page">
    <Starfield />
    <header class="hero home-hero">
      <div class="hero-body">
        <div class="container is-max-desktop">
          <div class="columns is-vcentered is-variable is-8-widescreen">
            <div class="column is-three-fifths">
              <p class="eyebrow hero-intro mb-5">
                <span class="status-dot" aria-hidden="true"></span> {{ t('home.intro') }}
              </p>
              <h1 class="title hero-title">
                {{ t('home.thoughtful') }}<br />{{ t('home.code') }}<br /><span
                  class="creative-accent"
                  >{{ t('home.curious') }}</span
                >
              </h1>
              <p class="is-size-5 mb-5">
                {{ t('home.description') }}
              </p>
              <div class="buttons">
                <a class="button is-primary" href="#about"
                  >{{ t('home.aboutLink') }}
                  <IconArrowDown :size="20" class="ml-3" aria-hidden="true"
                /></a>
                <a class="button is-text" href="#projects">{{ t('common.work') }}</a>
              </div>
            </div>
            <div class="column">
              <WolfArtwork />
            </div>
          </div>
        </div>
      </div>
    </header>

    <section id="about" class="section section-divider" aria-labelledby="about-heading">
      <div class="container is-max-desktop">
        <div class="columns is-variable is-8-widescreen">
          <div class="column is-one-third">
            <p class="eyebrow mb-3">{{ t('home.aboutLabel') }}</p>
            <h2 id="about-heading" class="title is-2">
              {{ t('home.person') }}<br />{{ t('home.behind') }}
            </h2>
          </div>
          <div class="column content is-medium">
            <p>{{ t('home.background') }}</p>
            <p>{{ t('home.projectsIntro') }}</p>
            <RouterLink :to="{ name: 'about' }" class="is-inline-flex is-align-items-center mb-4"
              >{{ t('home.more') }} <IconArrowUpRight :size="20" class="ml-2" aria-hidden="true"
            /></RouterLink>
            <p class="eyebrow mt-5 mb-3">{{ t('common.territory') }}</p>
            <div class="tags">
              <span
                v-for="skill in ['PHP', 'Laravel', 'REST APIs', 'SQL', 'Redis', 'GitLab CI/CD']"
                :key="skill"
                class="tag is-light"
                >{{ skill }}</span
              >
            </div>
          </div>
        </div>
      </div>
    </section>

    <section id="projects" class="section section-divider" aria-labelledby="projects-heading">
      <div class="container is-max-desktop">
        <p class="eyebrow mb-3">{{ t('home.workLabel') }}</p>
        <h2 id="projects-heading" class="title is-2">{{ t('projects.heading') }}</h2>
        <p class="mb-6">{{ t('home.workDescription') }}</p>

        <ProjectList :limit="2" />
        <RouterLink :to="{ name: 'projects' }" class="button is-text mt-5"
          >{{ t('home.allProjects') }} <IconArrowUpRight :size="20" class="ml-2" aria-hidden="true"
        /></RouterLink>
      </div>
    </section>
    <section id="now" class="section section-divider" aria-labelledby="now-heading">
      <div class="container is-max-desktop">
        <p class="eyebrow mb-3">{{ t('home.nowLabel') }}</p>
        <h2 id="now-heading" class="title is-2">{{ t('home.nowHeading') }}</h2>
        <p class="mb-6">{{ t('home.nowDescription') }}</p>
        <div class="columns is-variable is-6-tablet now-grid">
          <div class="column">
            <p class="eyebrow mb-3">{{ t('home.development') }}</p>
            <h3 class="title is-4">{{ t('home.connectionsHeading') }}</h3>
            <p>{{ t('home.connections') }}</p>
          </div>
          <div class="column">
            <p class="eyebrow mb-3">{{ t('home.building') }}</p>
            <h3 class="title is-4">{{ t('home.placeHeading') }}</h3>
            <p>{{ t('home.place') }}</p>
          </div>
          <div class="column">
            <p class="eyebrow mb-3">{{ t('home.scenes') }}</p>
            <h3 class="title is-4">{{ t('home.storyHeading') }}</h3>
            <p>{{ t('home.story') }}</p>
          </div>
        </div>
      </div>
    </section>
    <section class="section section-divider" aria-labelledby="journal-heading">
      <div class="container is-max-desktop">
        <p class="eyebrow mb-3">04 / {{ t('journal.label') }}</p>
        <h2 id="journal-heading" class="title is-2">{{ t('journal.heading') }}</h2>
        <p class="mb-5">{{ t('journal.intro') }}</p>
        <RouterLink :to="{ name: 'journal' }" class="button is-text"
          >{{ t('journal.visit') }}<IconArrowUpRight :size="20" class="ml-2" aria-hidden="true"
        /></RouterLink>
      </div>
    </section>
  </main>
</template>
