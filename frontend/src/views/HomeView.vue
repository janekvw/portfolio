<script setup>
import { useI18n } from 'vue-i18n'
import { computed, onMounted, onUnmounted, ref, watch } from 'vue'
import { RouterLink } from 'vue-router'
import { IconArrowUpRight } from '../icons.js'
import ProjectList from '../components/ProjectList.vue'
import PixelWolf from '../components/PixelWolf.vue'
import Starfield from '../components/Starfield.vue'

const { t } = useI18n({ useScope: 'global' })

// The introduction types itself out once, like an RPG dialog. Screen readers get
// the full sentence immediately; a click or reduced motion shows it all at once.
const introduction = computed(() => t('home.description'))
const typed = ref('')
const typingDone = ref(false)
let typingTimer
let typingDelay
function finishTyping() {
  clearTimeout(typingDelay)
  clearInterval(typingTimer)
  typed.value = introduction.value
  typingDone.value = true
}
function typeIntroduction() {
  const text = introduction.value
  let shown = 0
  typingTimer = setInterval(() => {
    shown += 1
    typed.value = text.slice(0, shown)
    if (shown >= text.length) finishTyping()
  }, 32)
}
watch(introduction, finishTyping)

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
  if (motionPreference.matches) {
    finishTyping()
    return
  }
  typingDelay = setTimeout(typeIntroduction, 450)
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
  clearTimeout(typingDelay)
  clearInterval(typingTimer)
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
              <h1 class="title hero-title">
                {{ t('home.thoughtful') }}<br />{{ t('home.code') }}<br />{{ t('home.curious') }}
              </h1>
            </div>
            <div class="column">
              <PixelWolf />
            </div>
          </div>
          <div class="pixel-dialog">
            <p class="pixel-dialog-speaker" aria-hidden="true">Janek</p>
            <p class="pixel-dialog-text" @click="finishTyping">
              <span class="is-sr-only">{{ introduction }}</span>
              <span class="pixel-dialog-ghost" aria-hidden="true">{{ introduction }}</span>
              <span aria-hidden="true">{{ typed }}</span>
            </p>
            <div class="pixel-dialog-choices">
              <a class="button is-primary px-cursor" href="#about">{{ t('home.aboutLink') }}</a>
              <a class="button is-text px-cursor" href="#projects">{{ t('common.work') }}</a>
            </div>
            <span v-if="typingDone" class="pixel-dialog-more" aria-hidden="true"></span>
          </div>
        </div>
      </div>
    </header>

    <section id="about" class="section section-divider" aria-labelledby="about-heading">
      <div class="container is-max-desktop">
        <div class="columns is-variable is-8-widescreen">
          <div class="column is-one-third">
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
        <h2 id="journal-heading" class="title is-2">{{ t('journal.heading') }}</h2>
        <p class="mb-5">{{ t('journal.intro') }}</p>
        <RouterLink :to="{ name: 'journal' }" class="button is-text"
          >{{ t('journal.visit') }}<IconArrowUpRight :size="20" class="ml-2" aria-hidden="true"
        /></RouterLink>
      </div>
    </section>
  </main>
</template>
