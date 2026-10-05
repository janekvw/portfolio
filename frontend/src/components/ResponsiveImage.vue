<script setup>
import { computed } from 'vue'
const props = defineProps({
  image: { type: Object, required: true },
  eager: { type: Boolean, default: false },
  sizes: { type: String, default: '(max-width: 768px) calc(100vw - 48px), 960px' },
})
const srcset = computed(() => {
  const widths = new Map([
    [props.image.thumbnailWidth, props.image.thumbnailUrl],
    [props.image.mediumWidth, props.image.mediumUrl],
    [props.image.width, props.image.url],
  ])
  return [...widths]
    .sort(([a], [b]) => a - b)
    .map(([width, url]) => `${url} ${width}w`)
    .join(', ')
})
</script>

<template>
  <img
    :src="image.thumbnailUrl"
    :srcset="srcset"
    :sizes="sizes"
    :alt="image.alt"
    :width="image.width"
    :height="image.height"
    :loading="eager ? 'eager' : 'lazy'"
    :fetchpriority="eager ? 'high' : 'auto'"
    decoding="async"
    class="responsive-image"
  />
</template>
