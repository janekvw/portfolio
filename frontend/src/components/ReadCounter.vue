<script setup>
import { onMounted, onUnmounted, ref } from 'vue'
import { useI18n } from 'vue-i18n'
import { readSession, trackVisibleRead } from '../read-tracking'

const props = defineProps({
  type: { type: String, required: true },
  id: { type: Number, required: true },
})
const { t } = useI18n()
const count = ref(null)
const request = new AbortController()
let stop
onMounted(async () => {
  const url = `/api/reads/${encodeURIComponent(props.type)}/${props.id}`
  if (navigator.doNotTrack !== '1' && !navigator.globalPrivacyControl) {
    stop = trackVisibleRead(async () => {
      try {
        await fetch(url, {
          method: 'POST',
          headers: { 'Content-Type': 'application/json' },
          body: JSON.stringify({ session: readSession() }),
          signal: request.signal,
        })
      } catch {
        /* Statistics must never interrupt reading. */
      }
    })
  }
  try {
    const response = await fetch(url, { signal: request.signal, cache: 'no-store' })
    if (response.ok) count.value = (await response.json()).total
  } catch {
    /* Leave the counter out when unavailable. */
  }
})
onUnmounted(() => {
  stop?.()
  request.abort()
})
</script>

<template>
  <p
    class="read-count is-size-7 mb-4"
    :title="count === null ? undefined : t('analytics.counterHint')"
  >
    <template v-if="count !== null">{{ t('analytics.reads', { count }) }}</template>
  </p>
</template>

<style scoped>
.read-count {
  min-height: 1.5em;
}
</style>
