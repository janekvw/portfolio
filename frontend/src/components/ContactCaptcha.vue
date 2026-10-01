<script setup>
import { onMounted, onBeforeUnmount, ref } from 'vue'
import { loadTurnstile } from '../turnstile'

const emit = defineEmits(['token'])
const container = ref(null)
const error = ref('')
const sitekey = import.meta.env.VITE_TURNSTILE_SITE_KEY ||
  (import.meta.env.DEV ? '1x00000000000000000000AA' : '')
let widget
let api
let disposed = false

async function initialize() {
  error.value = ''
  if (!sitekey) {
    error.value = 'Verification is unavailable. Please try again later.'
    return
  }
  try {
    api = await loadTurnstile()
    if (disposed) return
    widget = api.render(container.value, {
      sitekey,
      size: 'flexible',
      callback: (token) => { error.value = ''; emit('token', token) },
      'expired-callback': () => emit('token', ''),
      'error-callback': () => {
        emit('token', '')
        error.value = 'Verification failed. Please retry.'
      },
    })
  } catch {
    if (!disposed) error.value = 'Verification could not load. Check your connection or content blocker and retry.'
  }
}

function reset() {
  emit('token', '')
  if (widget !== undefined) api.reset(widget)
}

function retry() {
  error.value = ''
  if (widget !== undefined) reset()
  else initialize()
}

defineExpose({ reset })
onMounted(initialize)
onBeforeUnmount(() => {
  disposed = true
  if (widget !== undefined) api.remove(widget)
})
</script>

<template>
  <div class="my-4">
    <div ref="container"></div>
    <p v-if="error" role="alert" class="help is-danger">{{ error }}
      <button type="button" class="button is-small is-text" @click="retry">Retry verification</button>
    </p>
  </div>
</template>
