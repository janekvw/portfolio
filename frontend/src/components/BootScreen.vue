<script setup>
import { onMounted, onUnmounted, ref } from 'vue'
import { useI18n } from 'vue-i18n'

const emit = defineEmits(['done'])
const { t } = useI18n({ useScope: 'global' })
const lines = ['boot.system', 'boot.sprite', 'boot.bag', 'boot.ready']
const shown = ref(0)
const leaving = ref(false)
let timers = []

// Remember it for this visit, so a reload or the next page does not show it again.
function remember() {
  try {
    sessionStorage.setItem('site-booted', 'true')
  } catch {
    // Storage may be blocked; the intro is then skipped (see index.html).
  }
}
function finish() {
  if (leaving.value) return
  leaving.value = true
  timers.forEach(clearTimeout)
  timers = [setTimeout(() => emit('done'), 300)]
}

onMounted(() => {
  remember()
  timers = lines.map((_, index) => setTimeout(() => (shown.value = index + 1), 250 + index * 320))
  timers.push(setTimeout(finish, 250 + lines.length * 320 + 450))
  document.addEventListener('keydown', finish)
  document.addEventListener('pointerdown', finish)
})
onUnmounted(() => {
  timers.forEach(clearTimeout)
  document.removeEventListener('keydown', finish)
  document.removeEventListener('pointerdown', finish)
})
</script>

<template>
  <!-- Decoration only: under two seconds, skipped by any key or click. -->
  <div class="boot-screen" :class="{ 'is-leaving': leaving }" aria-hidden="true">
    <div class="boot-console">
      <p v-for="(line, index) in lines.slice(0, shown)" :key="line" class="boot-line">
        <span>{{ t(line) }}</span>
        <span v-if="index > 0 && index < lines.length - 1" class="boot-ok">OK</span>
      </p>
      <span class="boot-caret"></span>
    </div>
    <p class="boot-skip">{{ t('boot.skip') }}</p>
  </div>
</template>

<style scoped>
.boot-screen {
  position: fixed;
  inset: 0;
  z-index: 100;
  display: grid;
  place-items: center;
  padding: 2rem;
  background: var(--boot-fill, var(--px-ink));
  color: var(--px-text);
  font-size: clamp(1.1rem, 2.5vw, 1.5rem);
  transition: opacity 300ms steps(3);
}
/* In the light theme --px-ink and --px-text are the same dark color, so the
   page hands the screen its light panel color instead. */
:global(.is-retro[data-theme='light']) {
  --boot-fill: var(--px-panel);
}
.boot-screen.is-leaving {
  opacity: 0;
}
.boot-console {
  width: min(32rem, 100%);
  min-height: 9rem;
}
.boot-line {
  display: flex;
  gap: 1rem;
  justify-content: space-between;
  margin-bottom: 0.4rem;
}
.boot-ok {
  color: var(--px-moss);
}
.boot-caret {
  display: inline-block;
  width: 0.6em;
  height: 1.1em;
  background: var(--px-ember);
  animation: boot-blink 800ms steps(2) infinite;
}
.boot-skip {
  position: absolute;
  bottom: 2rem;
  color: var(--px-muted);
  font-size: 1rem;
}
@keyframes boot-blink {
  50% {
    opacity: 0;
  }
}
</style>
