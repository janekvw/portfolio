<script setup>
import { onMounted, onUnmounted, ref } from 'vue'
import { RouterLink } from 'vue-router'
import { IconArrowDown, IconArrowUpRight } from '@tabler/icons-vue'
import ProjectList from '../components/ProjectList.vue'
import WolfArtwork from '../components/WolfArtwork.vue'
import Starfield from '../components/Starfield.vue'

const homepage = ref(null)
let revealObserver
let motionPreference

function revealAll() {
  revealObserver?.disconnect()
  homepage.value?.querySelectorAll('.scroll-reveal').forEach(element => {
    element.classList.remove('scroll-reveal')
  })
}

onMounted(() => {
  motionPreference = window.matchMedia('(prefers-reduced-motion: reduce)')
  if (motionPreference.matches) return
  motionPreference.addEventListener('change', revealAll)
  revealObserver = new IntersectionObserver(entries => {
    entries.forEach(entry => {
      if (!entry.isIntersecting) return
      entry.target.classList.add('is-revealed')
      revealObserver.unobserve(entry.target)
    })
  }, { threshold: 0, rootMargin: '0px 0px -100px 0px' })

  // Keep content already on screen visible, including restored scroll positions.
  homepage.value.querySelectorAll('section > .container').forEach(element => {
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
          <div class="columns is-vcentered is-variable is-8">
            <div class="column is-three-fifths">
              <p class="eyebrow hero-intro mb-5"><span class="status-dot" aria-hidden="true"></span> Janek / Developer &amp; curious human</p>
              <h1 class="title hero-title">Thoughtful<br />code.<br /><span class="creative-accent">Curious mind.</span></h1>
              <p class="is-size-5 mb-5">
                I build for the web. This is a home for my projects,
                ideas, and the details behind them.
              </p>
              <div class="buttons">
                <a class="button is-primary" href="#about">A little about me <IconArrowDown :size="20" class="ml-3" aria-hidden="true" /></a>
                <a class="button is-text" href="#projects">Explore my work</a>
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
        <div class="columns is-variable is-8">
          <div class="column is-one-third">
            <p class="eyebrow mb-3">01 / About</p>
            <h2 id="about-heading" class="title is-2">The person<br />behind the code.</h2>
          </div>
          <div class="column content is-medium">
            <p>I'm an experienced PHP and Laravel developer who enjoys understanding how the pieces fit together—from an API request to the infrastructure that keeps it running.</p>
            <p>Here you'll find my projects and a closer look at the ideas and decisions behind them.</p>
            <RouterLink :to="{ name: 'about' }" class="is-inline-flex is-align-items-center mb-4">More about me <IconArrowUpRight :size="20" class="ml-2" aria-hidden="true" /></RouterLink>
            <p class="eyebrow mt-5 mb-3">My familiar territory</p>
            <div class="tags">
              <span v-for="skill in ['PHP', 'Laravel', 'REST APIs', 'SQL', 'Redis', 'GitLab CI/CD']" :key="skill" class="tag is-light">{{ skill }}</span>
            </div>
          </div>
        </div>
      </div>
    </section>

    <section id="projects" class="section section-divider" aria-labelledby="projects-heading">
      <div class="container is-max-desktop">
        <p class="eyebrow mb-3">02 / Work</p>
        <h2 id="projects-heading" class="title is-2">On my workbench.</h2>
        <p class="mb-6">A closer look at my projects and the decisions behind them.</p>

        <ProjectList :limit="2" />
        <RouterLink :to="{ name: 'projects' }" class="button is-text mt-5">View all projects <IconArrowUpRight :size="20" class="ml-2" aria-hidden="true" /></RouterLink>
      </div>
    </section>
    <section id="now" class="section section-divider" aria-labelledby="now-heading">
      <div class="container is-max-desktop">
        <p class="eyebrow mb-3">03 / Now</p>
        <h2 id="now-heading" class="title is-2">Following my curiosity.</h2>
        <p class="mb-6">A few things that hold my attention.</p>
        <div class="columns is-variable is-6 now-grid">
          <div class="column">
            <p class="eyebrow mb-3">Development</p>
            <h3 class="title is-4">How the pieces fit together.</h3>
            <p>From APIs and databases to queues and deployment: the connections are as interesting to me as the individual parts.</p>
          </div>
          <div class="column">
            <p class="eyebrow mb-3">Building</p>
            <h3 class="title is-4">A place that feels like me.</h3>
            <p>Shaping a personal space for my projects and ideas, with attention to the small details.</p>
          </div>
          <div class="column">
            <p class="eyebrow mb-3">Behind the scenes</p>
            <h3 class="title is-4">More than the finished result.</h3>
            <p>Sharing the choices, challenges, and solutions that give each project its own story.</p>
          </div>
        </div>
      </div>
    </section>
  </main>
</template>
