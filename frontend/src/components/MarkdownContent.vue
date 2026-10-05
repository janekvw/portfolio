<script setup>
import { computed, onUnmounted, ref, watch } from 'vue'
import { useI18n } from 'vue-i18n'
import { renderMarkdown, uploadedImageIds } from '../markdown'
const props = defineProps({ text: { type: String, default: '' } })
const { locale, t } = useI18n()
const images = ref([])
const loading = ref(false)
let request
const ids = computed(() => uploadedImageIds(props.text).join(','))
watch(
  [ids, locale],
  async () => {
    request?.abort()
    images.value = []
    loading.value = false
    if (!ids.value) return
    const current = new AbortController()
    request = current
    loading.value = true
    try {
      const response = await fetch(`/api/media?ids=${ids.value}`, {
        headers: { 'Accept-Language': locale.value },
        signal: current.signal,
      })
      if (!response.ok) return
      const data = await response.json()
      if (!current.signal.aborted) images.value = data
    } catch {
      /* Keep the story readable using image descriptions if metadata is unavailable. */
    } finally {
      if (!current.signal.aborted) loading.value = false
    }
  },
  { immediate: true },
)
onUnmounted(() => request?.abort())
const html = computed(() => renderMarkdown(props.text, images.value))
</script>
<template>
  <p v-if="loading" role="status">{{ t('journal.loading') }}</p>
  <!-- eslint-disable-next-line vue/no-v-html -- Our Markdown renderer escapes HTML and restricts image URLs; covered by security regression tests. -->
  <div v-else class="content journal-body" v-html="html"></div>
</template>
