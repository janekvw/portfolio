<script setup>
import { reactive, ref } from 'vue'
import { IconMail, IconBrandLinkedin } from '@tabler/icons-vue'
import ContactCaptcha from '../components/ContactCaptcha.vue'

const form = reactive({ name: '', email: '', message: '', website: '' })
const captcha = ref(null)
const captchaToken = ref('')
const sending = ref(false)
const errors = ref({})
const error = ref('')
const success = ref(false)

async function sendMessage() {
  if (sending.value || !captchaToken.value) return
  sending.value = true
  errors.value = {}
  error.value = ''
  success.value = false
  try {
    const response = await fetch('/api/contact', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ ...form, captchaToken: captchaToken.value }),
      signal: AbortSignal.timeout(30000),
    })
    if (response.status === 400) {
      const body = await response.json()
      errors.value = body.errors || {}
      error.value = Object.keys(errors.value).length ? 'Please check the highlighted fields.' : 'Please complete the verification again and retry.'
      return
    }
    if (response.status === 429) {
      const seconds = Number(response.headers.get('Retry-After')) || 900
      error.value = `Too many attempts. Please try again in ${Math.ceil(seconds / 60)} minute(s).`
      return
    }
    if (!response.ok) throw new Error('Sending failed')
    success.value = true
    Object.assign(form, { name: '', email: '', message: '' })
  } catch {
    error.value = "We couldn't confirm your message was received. Your text is still here; please try again in a moment."
  } finally {
    sending.value = false
    captcha.value?.reset()
  }
}
</script>

<template>
  <main class="section">
    <div class="container is-max-desktop">
      <p class="eyebrow mb-4">Contact</p>
      <h1 class="title is-1">Let's start a conversation.</h1>
      <p class="is-size-5 mb-6">A question, an interesting idea, or just a hello.</p>
      <div class="columns is-variable is-8">
        <div class="column is-two-thirds">
          <p v-if="success" role="status" class="notification is-success is-light">Thanks! Your message has been received.</p>
          <p v-if="error" role="alert" class="notification is-danger is-light">{{ error }}</p>
          <form :aria-busy="sending" @submit.prevent="sendMessage">
            <fieldset :disabled="sending">
              <legend class="is-sr-only">Send a message</legend>
              <div class="contact-honeypot" aria-hidden="true" inert>
                <label for="contact-website">Leave this field empty</label>
                <input id="contact-website" v-model="form.website" name="website" type="text" tabindex="-1" autocomplete="off" maxlength="200" />
              </div>
              <div class="field">
                <label class="label" for="contact-name">Name</label>
                <div class="control"><input id="contact-name" v-model="form.name" :aria-invalid="errors.name ? true : undefined" :aria-describedby="errors.name ? 'name-error' : undefined" maxlength="100" name="name" class="input" type="text" autocomplete="name" required /></div>
                <p v-if="errors.name" id="name-error" class="help is-danger">{{ errors.name }}</p>
              </div>
              <div class="field">
                <label class="label" for="contact-email">Email</label>
                <div class="control"><input id="contact-email" v-model="form.email" :aria-invalid="errors.email ? true : undefined" :aria-describedby="errors.email ? 'email-error' : undefined" maxlength="254" name="email" class="input" type="email" autocomplete="email" required /></div>
                <p v-if="errors.email" id="email-error" class="help is-danger">{{ errors.email }}</p>
              </div>
              <div class="field">
                <label class="label" for="contact-message">Message</label>
                <div class="control"><textarea id="contact-message" v-model="form.message" :aria-invalid="errors.message ? true : undefined" :aria-describedby="errors.message ? 'message-error' : undefined" maxlength="5000" name="message" class="textarea" rows="6" required></textarea></div>
                <p v-if="errors.message" id="message-error" class="help is-danger">{{ errors.message }}</p>
              </div>
              <ContactCaptcha ref="captcha" @token="captchaToken = $event" />
              <p v-if="errors.captchaToken" class="help is-danger">{{ errors.captchaToken }}</p>
              <button type="submit" class="button is-primary mt-4" :disabled="sending || !captchaToken" :class="{ 'is-loading': sending }">{{ sending ? 'Sending...' : 'Send message' }} <IconMail :size="20" class="ml-2" aria-hidden="true" /></button>
            </fieldset>
          </form>
        </div>
        <aside class="column">
          <h2 class="title is-4">Elsewhere</h2>
          <p class="mb-4">Public contact details will be added here soon.</p>
          <p class="is-flex is-align-items-center mb-3"><IconMail :size="20" class="mr-2" aria-hidden="true" /> Email · coming soon</p>
          <p class="is-flex is-align-items-center"><IconBrandLinkedin :size="20" class="mr-2" aria-hidden="true" /> LinkedIn · coming soon</p>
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
