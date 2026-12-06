<script setup>
import { useI18n } from 'vue-i18n'
import { reactive, ref, watch } from 'vue'
import { IconMail, IconBrandLinkedin } from '../icons.js'
import ContactCaptcha from '../components/ContactCaptcha.vue'

const { t, locale } = useI18n({ useScope: 'global' })

const form = reactive({ name: '', email: '', message: '', website: '' })
const captcha = ref(null)
const captchaToken = ref('')
const sending = ref(false)
const errors = ref({})
const error = ref('')
const success = ref(false)
const retryMinutes = ref(0)
watch(locale, () => {
  errors.value = {}
})

async function sendMessage() {
  if (sending.value || !captchaToken.value) return
  sending.value = true
  errors.value = {}
  error.value = ''
  success.value = false
  try {
    const response = await fetch('/api/contact', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json', 'Accept-Language': locale.value },
      body: JSON.stringify({ ...form, captchaToken: captchaToken.value }),
      signal: AbortSignal.timeout(30000),
    })
    if (response.status === 400) {
      const body = await response.json()
      errors.value = body.errors || {}
      error.value = Object.keys(errors.value).length ? 'contact.check' : 'contact.verify'
      return
    }
    if (response.status === 429) {
      const seconds = Number(response.headers.get('Retry-After')) || 900
      retryMinutes.value = Math.ceil(seconds / 60)
      error.value = 'contact.rateLimit'
      return
    }
    if (!response.ok) throw new Error('Sending failed')
    success.value = true
    Object.assign(form, { name: '', email: '', message: '' })
  } catch {
    error.value = 'contact.error'
  } finally {
    sending.value = false
    captcha.value?.reset()
  }
}
</script>

<template>
  <main class="section">
    <div class="container is-max-desktop">
      <p class="eyebrow mb-4">{{ t('nav.contact') }}</p>
      <h1 class="title is-1">{{ t('contact.heading') }}</h1>
      <p class="is-size-5 mb-6">{{ t('contact.description') }}</p>
      <div class="columns is-variable is-8-widescreen">
        <div class="column is-two-thirds">
          <p v-if="success" role="status" class="notification is-success is-light">
            {{ t('contact.success') }}
          </p>
          <p v-if="error" role="alert" class="notification is-danger is-light">
            {{ t(error, { minutes: retryMinutes }) }}
          </p>
          <form :aria-busy="sending" @submit.prevent="sendMessage">
            <fieldset :disabled="sending">
              <legend class="is-sr-only">{{ t('contact.send') }}</legend>
              <div class="contact-honeypot" aria-hidden="true" inert>
                <label for="contact-website">{{ t('contact.honeypot') }}</label>
                <input
                  id="contact-website"
                  v-model="form.website"
                  name="website"
                  type="text"
                  tabindex="-1"
                  autocomplete="off"
                  maxlength="200"
                />
              </div>
              <div class="field">
                <label class="label" for="contact-name">{{ t('contact.name') }}</label>
                <div class="control">
                  <input
                    id="contact-name"
                    v-model="form.name"
                    :aria-invalid="errors.name ? true : undefined"
                    :aria-describedby="errors.name ? 'name-error' : undefined"
                    maxlength="100"
                    name="name"
                    class="input"
                    type="text"
                    autocomplete="name"
                    required
                  />
                </div>
                <p v-if="errors.name" id="name-error" class="help is-danger">{{ errors.name }}</p>
              </div>
              <div class="field">
                <label class="label" for="contact-email">{{ t('contact.email') }}</label>
                <div class="control">
                  <input
                    id="contact-email"
                    v-model="form.email"
                    :aria-invalid="errors.email ? true : undefined"
                    :aria-describedby="errors.email ? 'email-error' : undefined"
                    maxlength="254"
                    name="email"
                    class="input"
                    type="email"
                    autocomplete="email"
                    required
                  />
                </div>
                <p v-if="errors.email" id="email-error" class="help is-danger">
                  {{ errors.email }}
                </p>
              </div>
              <div class="field">
                <label class="label" for="contact-message">{{ t('contact.message') }}</label>
                <div class="control">
                  <textarea
                    id="contact-message"
                    v-model="form.message"
                    :aria-invalid="errors.message ? true : undefined"
                    :aria-describedby="errors.message ? 'message-error' : undefined"
                    maxlength="5000"
                    name="message"
                    class="textarea"
                    rows="6"
                    required
                  ></textarea>
                </div>
                <p v-if="errors.message" id="message-error" class="help is-danger">
                  {{ errors.message }}
                </p>
              </div>
              <ContactCaptcha ref="captcha" @token="captchaToken = $event" />
              <p v-if="errors.captchaToken" class="help is-danger">{{ errors.captchaToken }}</p>
              <button
                type="submit"
                class="button is-primary mt-4"
                :disabled="sending || !captchaToken"
                :class="{ 'is-loading': sending }"
              >
                {{ t(sending ? 'contact.sending' : 'contact.submit') }}
                <IconMail :size="20" class="ml-2" aria-hidden="true" />
              </button>
            </fieldset>
          </form>
        </div>
        <aside class="column">
          <div class="pixel-panel">
            <h2 class="title is-4">{{ t('contact.elsewhere') }}</h2>
            <p class="mb-4">{{ t('contact.details') }}</p>
            <p class="is-flex is-align-items-center mb-3">
              <IconMail :size="20" class="mr-2" aria-hidden="true" /> {{ t('common.emailSoon') }}
            </p>
            <p class="is-flex is-align-items-center">
              <IconBrandLinkedin :size="20" class="mr-2" aria-hidden="true" />
              {{ t('common.linkedinSoon') }}
            </p>
          </div>
        </aside>
      </div>
    </div>
  </main>
</template>

<style scoped>
.contact-honeypot {
  position: absolute;
  width: 1px;
  height: 1px;
  overflow: hidden;
  clip-path: inset(50%);
}
</style>
