<script setup>
import { computed, ref, watch } from 'vue'
import { useI18n } from 'vue-i18n'

// Windows has no flags among its emoji, so these are drawings. Only the ones shown are loaded.
const flags = import.meta.glob('../../node_modules/flag-icons/flags/4x3/??.svg', {
  query: '?no-inline',
  import: 'default',
})

const props = defineProps({ code: { type: String, required: true } })
const { locale } = useI18n({ useScope: 'global' })
const source = ref()
const country = computed(() => {
  try {
    return new Intl.DisplayNames(locale.value, { type: 'region' }).of(props.code)
  } catch {
    return props.code
  }
})

watch(
  () => props.code,
  async (code) => {
    source.value = undefined
    const load = flags[`../../node_modules/flag-icons/flags/4x3/${code.toLowerCase()}.svg`]
    // A missing flag is no reason to disturb the list.
    const url = await load?.().catch(() => undefined)
    if (code === props.code) source.value = url
  },
  { immediate: true },
)
</script>

<template>
  <img
    v-if="source"
    class="country-flag"
    :src="source"
    :alt="country"
    :title="country"
    width="24"
    height="18"
  />
</template>

<style scoped>
.country-flag {
  display: inline-block;
  width: 24px;
  height: 18px;
  vertical-align: -2px;
  outline: 2px solid var(--px-line, var(--site-border));
}
</style>
