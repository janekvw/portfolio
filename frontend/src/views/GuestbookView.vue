<script setup>
import { computed, onMounted, onUnmounted, reactive, ref, watch } from 'vue'
import { useI18n } from 'vue-i18n'
import ContactCaptcha from '../components/ContactCaptcha.vue'

const { t, locale } = useI18n({ useScope: 'global' })
const entries = ref([])
const page = ref(0)
const totalPages = ref(0)
const loading = ref(true)
const loadFailed = ref(false)
const form = reactive({ name: '', message: '', website: '' })
const captcha = ref(null)
const captchaToken = ref('')
const sending = ref(false)
const errors = ref({})
const error = ref('')
const sent = ref(false)
const remaining = computed(() => 500 - form.message.length)
const dateFormat = computed(
  () => new Intl.DateTimeFormat(locale.value, { day: 'numeric', month: 'long', year: 'numeric' }),
)
let refreshes = []

async function load(target = page.value) {
  loading.value = true
  loadFailed.value = false
  try {
    const response = await fetch(`/api/guestbook?page=${target}`, { cache: 'no-store' })
    if (!response.ok) throw new Error(`Guestbook failed with ${response.status}`)
    const body = await response.json()
    entries.value = body.items
    page.value = body.page
    totalPages.value = body.totalPages
  } catch {
    loadFailed.value = true
  } finally {
    loading.value = false
  }
}

async function submit() {
  if (sending.value || !captchaToken.value) return
  sending.value = true
  errors.value = {}
  error.value = ''
  sent.value = false
  try {
    const response = await fetch('/api/guestbook', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json', 'Accept-Language': locale.value },
      body: JSON.stringify({ ...form, captchaToken: captchaToken.value }),
      signal: AbortSignal.timeout(30000),
    })
    if (response.status === 400) {
      errors.value = (await response.json().catch(() => ({}))).errors || {}
      error.value = Object.keys(errors.value).length ? 'guestbook.check' : 'contact.verify'
      return
    }
    if (response.status === 429) {
      error.value = 'guestbook.rateLimit'
      return
    }
    if (!response.ok) throw new Error('Sending failed')
    sent.value = true
    Object.assign(form, { name: '', message: '' })
    // The entry appears after its background check; look again a little later.
    refreshes.forEach(clearTimeout)
    refreshes = [5000, 15000].map((delay) => setTimeout(() => load(0), delay))
  } catch {
    error.value = 'guestbook.error'
  } finally {
    sending.value = false
    captcha.value?.reset()
  }
}

watch(locale, () => {
  errors.value = {}
})
onMounted(() => load(0))
onUnmounted(() => refreshes.forEach(clearTimeout))
</script>

<template>
  <main class="section">
    <div class="container is-max-desktop">
      <p class="eyebrow mb-4">{{ t('guestbook.label') }}</p>
      <h1 class="title is-1">{{ t('guestbook.heading') }}</h1>
      <p class="is-size-5 mb-6">{{ t('guestbook.description') }}</p>
      <div class="columns is-variable is-8-widescreen">
        <section class="column is-7" aria-labelledby="guestbook-entries">
          <h2 id="guestbook-entries" class="is-sr-only">{{ t('guestbook.entries') }}</h2>
          <p v-if="loading && !entries.length" role="status">{{ t('guestbook.loading') }}</p>
          <div v-else-if="loadFailed" class="notification is-danger is-light" role="alert">
            <p>{{ t('guestbook.loadError') }}</p>
            <button type="button" class="button is-text mt-3" @click="load()">
              {{ t('common.retry') }}
            </button>
          </div>
          <p v-else-if="!entries.length" class="guestbook-empty">{{ t('guestbook.empty') }}</p>
          <ol v-else class="guestbook-list">
            <li v-for="entry in entries" :key="`${entry.createdAt}-${entry.name}`">
              <article class="pixel-dialog guestbook-entry">
                <h3 class="pixel-dialog-speaker">{{ entry.name }}</h3>
                <p class="guestbook-message">{{ entry.message }}</p>
                <p class="guestbook-date">
                  <time :datetime="entry.createdAt">{{
                    dateFormat.format(new Date(entry.createdAt))
                  }}</time>
                </p>
              </article>
            </li>
          </ol>
          <nav
            v-if="totalPages > 1"
            class="pagination mt-5"
            role="navigation"
            :aria-label="t('guestbook.pages')"
          >
            <button
              type="button"
              class="pagination-previous"
              :disabled="page === 0 || loading"
              @click="load(page - 1)"
            >
              {{ t('guestbook.newer') }}
            </button>
            <button
              type="button"
              class="pagination-next"
              :disabled="page + 1 >= totalPages || loading"
              @click="load(page + 1)"
            >
              {{ t('guestbook.older') }}
            </button>
          </nav>
        </section>
        <aside class="column">
          <div class="pixel-panel">
            <h2 class="title is-4">{{ t('guestbook.write') }}</h2>
            <p v-if="sent" role="status" class="notification is-success is-light">
              {{ t('guestbook.sent') }}
            </p>
            <p v-if="error" role="alert" class="notification is-danger is-light">
              {{ t(error) }}
            </p>
            <form :aria-busy="sending" @submit.prevent="submit">
              <fieldset :disabled="sending">
                <legend class="is-sr-only">{{ t('guestbook.write') }}</legend>
                <div class="form-honeypot" aria-hidden="true" inert>
                  <label for="guestbook-website">{{ t('contact.honeypot') }}</label>
                  <input
                    id="guestbook-website"
                    v-model="form.website"
                    name="website"
                    type="text"
                    tabindex="-1"
                    autocomplete="off"
                    maxlength="200"
                  />
                </div>
                <div class="field">
                  <label class="label" for="guestbook-name">{{ t('guestbook.name') }}</label>
                  <div class="control">
                    <input
                      id="guestbook-name"
                      v-model="form.name"
                      :aria-invalid="errors.name ? true : undefined"
                      :aria-describedby="errors.name ? 'guestbook-name-error' : undefined"
                      class="input"
                      type="text"
                      maxlength="60"
                      autocomplete="nickname"
                      required
                    />
                  </div>
                  <p v-if="errors.name" id="guestbook-name-error" class="help is-danger">
                    {{ errors.name }}
                  </p>
                </div>
                <div class="field">
                  <label class="label" for="guestbook-message">{{ t('guestbook.message') }}</label>
                  <div class="control">
                    <textarea
                      id="guestbook-message"
                      v-model="form.message"
                      :aria-invalid="errors.message ? true : undefined"
                      aria-describedby="guestbook-message-help"
                      class="textarea"
                      rows="5"
                      minlength="2"
                      maxlength="500"
                      required
                    ></textarea>
                  </div>
                  <p id="guestbook-message-help" class="help">
                    <span v-if="errors.message" class="is-danger">{{ errors.message }}</span>
                    <span v-else>{{ t('guestbook.remaining', { count: remaining }) }}</span>
                  </p>
                </div>
                <p class="help mb-3">{{ t('guestbook.publicNote') }}</p>
                <ContactCaptcha ref="captcha" @token="captchaToken = $event" />
                <p v-if="errors.captchaToken" class="help is-danger">
                  {{ errors.captchaToken }}
                </p>
                <button
                  type="submit"
                  class="button is-primary mt-4"
                  :disabled="sending || !captchaToken"
                  :class="{ 'is-loading': sending }"
                >
                  {{ t(sending ? 'guestbook.sending' : 'guestbook.submit') }}
                </button>
              </fieldset>
            </form>
          </div>
        </aside>
      </div>
    </div>
  </main>
</template>

<style scoped>
.guestbook-list {
  display: grid;
  gap: 2.25rem;
  margin-top: 1rem;
  list-style: none;
}
.guestbook-entry {
  margin-inline: var(--px);
}
.guestbook-entry .pixel-dialog-speaker {
  margin: 0;
  font-size: 1rem;
}
.guestbook-message {
  white-space: pre-line;
  overflow-wrap: anywhere;
}
.guestbook-date {
  margin-top: 0.75rem;
  color: var(--px-muted);
  font-size: 0.85rem;
}
.guestbook-empty {
  color: var(--px-muted);
}
.help .is-danger {
  color: var(--px-berry);
}
</style>
