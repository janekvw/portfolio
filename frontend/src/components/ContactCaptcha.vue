<script setup>
import { useI18n } from 'vue-i18n'
import { onMounted, onBeforeUnmount, ref, watch } from 'vue'
import { loadTurnstile } from '../turnstile'

const { t, locale } = useI18n({ useScope: 'global' })

const emit = defineEmits(['token'])
const container = ref(null)
const error = ref('')
const sitekey =
  import.meta.env.VITE_TURNSTILE_SITE_KEY || (import.meta.env.DEV ? '1x00000000000000000000AA' : '')
let widget
let api
let disposed = false
let initialization = 0
let size = 'flexible'
let resizeObserver

async function initialize() {
  const currentInitialization = ++initialization
  error.value = ''
  if (!sitekey) {
    error.value = 'captcha.unavailable'
    return
  }
  try {
    api = await loadTurnstile()
    if (disposed || currentInitialization !== initialization) return
    widget = api.render(container.value, {
      sitekey,
      language: locale.value,
      size,
      callback: (token) => {
        error.value = ''
        emit('token', token)
      },
      'expired-callback': () => emit('token', ''),
      'error-callback': () => {
        emit('token', '')
        error.value = 'captcha.failed'
      },
    })
  } catch {
    if (!disposed && currentInitialization === initialization) error.value = 'captcha.loadError'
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

function recreate() {
  emit('token', '')
  if (widget !== undefined) api.remove(widget)
  widget = undefined
  initialize()
}
watch(locale, recreate)

defineExpose({ reset })
onMounted(() => {
  size = container.value.clientWidth < 300 ? 'compact' : 'flexible'
  initialize()
  // Flexible Turnstile has a 300px minimum; use compact in narrow form columns.
  resizeObserver = new ResizeObserver(([entry]) => {
    if (disposed || entry.contentRect.width === 0) return
    const nextSize = entry.contentRect.width < 300 ? 'compact' : 'flexible'
    if (nextSize !== size) {
      size = nextSize
      recreate()
    }
  })
  resizeObserver.observe(container.value)
})
onBeforeUnmount(() => {
  disposed = true
  resizeObserver?.disconnect()
  if (widget !== undefined) api.remove(widget)
})
</script>

<template>
  <div class="my-4">
    <div ref="container"></div>
    <p v-if="error" role="alert" class="help is-danger">
      {{ t(error) }}
      <button type="button" class="button is-small is-text" @click="retry">
        {{ t('captcha.retry') }}
      </button>
    </p>
  </div>
</template>
