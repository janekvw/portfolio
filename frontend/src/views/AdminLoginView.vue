<script setup>
import { ref } from 'vue'
import { useRouter } from 'vue-router'
import { useI18n } from 'vue-i18n'
import { IconLock, IconArrowRight } from '@tabler/icons-vue'
import { adminRequest, adminErrorKey } from '../admin-api'

const { t } = useI18n()
const router = useRouter()
const username = ref('')
const password = ref('')
const sending = ref(false)
const error = ref('')

async function login() {
  if (sending.value) return
  sending.value = true
  error.value = ''
  try {
    await adminRequest('login', {
      method: 'POST',
      body: new URLSearchParams({ username: username.value, password: password.value }),
    })
    password.value = ''
    await router.replace({ name: 'admin-projects' })
  } catch (failure) {
    error.value = failure.status === 401 ? 'admin.invalidLogin' : adminErrorKey(failure)
    password.value = ''
  } finally {
    sending.value = false
  }
}
</script>

<template>
  <main class="section admin-login">
    <div class="container" style="max-width: 440px">
      <p class="eyebrow mb-4">{{ t('admin.private') }}</p>
      <h1 class="title is-2">{{ t('admin.welcome') }}</h1>
      <p class="mb-5">{{ t('admin.loginDescription') }}</p>
      <form class="box admin-card" :aria-busy="sending" @submit.prevent="login">
        <IconLock :size="24" class="mb-4" aria-hidden="true" />
        <p v-if="error" class="notification is-danger is-light" role="alert">{{ t(error) }}</p>
        <div class="field">
          <label class="label" for="admin-username">{{ t('admin.username') }}</label>
          <div class="control">
            <input
              id="admin-username"
              v-model="username"
              class="input"
              autocomplete="username"
              required
              :disabled="sending"
            />
          </div>
        </div>
        <div class="field mb-5">
          <label class="label" for="admin-password">{{ t('admin.password') }}</label>
          <div class="control">
            <input
              id="admin-password"
              v-model="password"
              class="input"
              type="password"
              autocomplete="current-password"
              required
              :disabled="sending"
            />
          </div>
        </div>
        <button
          class="button is-primary is-fullwidth"
          :class="{ 'is-loading': sending }"
          :disabled="sending"
        >
          {{ t('admin.login') }} <IconArrowRight :size="18" class="ml-2" aria-hidden="true" />
        </button>
      </form>
    </div>
  </main>
</template>
