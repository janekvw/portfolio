<script setup>
import { ref } from 'vue'
import { useI18n } from 'vue-i18n'
import { IconUpload, IconX, IconArrowUp } from '@tabler/icons-vue'
import { adminRequest, adminErrorKey } from '../admin-api'

const props = defineProps({
  modelValue: { type: Array, default: () => [] },
  max: { type: Number, default: 8 },
  disabled: Boolean,
})
const emit = defineEmits(['update:modelValue', 'busy'])
const { t } = useI18n()
const alt = ref('')
const altNl = ref('')
const file = ref(null)
const input = ref(null)
const uploading = ref(false)
const loading = ref(false)
const error = ref('')
const library = ref([])
const open = ref(false)
const page = ref(0)
const totalPages = ref(0)

function select(image) {
  if (props.modelValue.some((selected) => selected.id === image.id)) return
  emit(
    'update:modelValue',
    props.max === 1 ? [image] : [...props.modelValue, image].slice(0, props.max),
  )
}
function remove(index) {
  emit(
    'update:modelValue',
    props.modelValue.filter((_, position) => position !== index),
  )
}
function first(index) {
  const images = [...props.modelValue]
  images.unshift(images.splice(index, 1)[0])
  emit('update:modelValue', images)
}
async function upload() {
  if (uploading.value || props.disabled) return
  error.value = ''
  if (!file.value || !alt.value.trim() || file.value.size > 5 * 1024 * 1024) {
    error.value = 'media.requirements'
    return
  }
  const data = new FormData()
  data.append('file', file.value)
  data.append('alt', alt.value)
  data.append('altNl', altNl.value)
  uploading.value = true
  emit('busy', true)
  try {
    const image = await adminRequest('images', { method: 'POST', body: data })
    select(image)
    file.value = null
    input.value.value = ''
    alt.value = ''
    altNl.value = ''
    if (open.value) await loadLibrary(0)
  } catch (failure) {
    error.value =
      failure.status === 400 || failure.status === 413
        ? 'media.requirements'
        : adminErrorKey(failure)
  } finally {
    uploading.value = false
    emit('busy', false)
  }
}
async function loadLibrary(next = 0) {
  open.value = true
  loading.value = true
  error.value = ''
  try {
    const data = await adminRequest(`images?page=${next}`)
    library.value = data.items
    page.value = data.page
    totalPages.value = data.totalPages
  } catch (failure) {
    error.value = adminErrorKey(failure)
  } finally {
    loading.value = false
  }
}
</script>

<template>
  <section class="media-picker mt-5">
    <h3 class="label">{{ t('media.images') }}</h3>
    <p class="help mb-4">{{ max === 1 ? t('media.coverHint') : t('media.galleryHint') }}</p>
    <div class="media-grid mb-4">
      <figure v-for="(image, index) in modelValue" :key="image.id" class="media-selection">
        <img
          :src="image.thumbnailUrl"
          :alt="image.alt"
          width="160"
          height="110"
          loading="lazy"
          decoding="async"
        />
        <figcaption class="is-size-7">
          {{ max > 1 && index === 0 ? t('media.cover') : image.alt }}
        </figcaption>
        <div class="buttons are-small mt-2">
          <button
            v-if="max > 1 && index > 0"
            type="button"
            class="button is-text"
            :disabled="disabled || uploading"
            @click="first(index)"
          >
            <IconArrowUp :size="16" aria-hidden="true" />{{ t('media.makeCover') }}
          </button>
          <button
            type="button"
            class="button is-text"
            :disabled="disabled || uploading"
            @click="remove(index)"
          >
            <IconX :size="16" aria-hidden="true" />{{ t('media.remove') }}
          </button>
        </div>
      </figure>
    </div>
    <fieldset :disabled="disabled || uploading">
      <legend class="is-sr-only">{{ t('media.upload') }}</legend>
      <div class="field">
        <label class="label is-size-7"
          >{{ t('media.file')
          }}<input
            ref="input"
            class="input mt-2"
            type="file"
            accept="image/jpeg,image/png"
            @change="file = $event.target.files[0] || null"
        /></label>
      </div>
      <div class="field">
        <label class="label is-size-7"
          >{{ t('media.altEn') }}<input v-model="alt" class="input mt-2" maxlength="300" lang="en"
        /></label>
      </div>
      <div class="field">
        <label class="label is-size-7"
          >{{ t('media.altNl')
          }}<input v-model="altNl" class="input mt-2" maxlength="300" lang="nl"
        /></label>
      </div>
      <p class="help mb-3">{{ t('media.requirements') }}</p>
      <div class="buttons">
        <button
          type="button"
          class="button is-small"
          :class="{ 'is-loading': uploading }"
          :disabled="!file || !alt.trim() || (max > 1 && modelValue.length >= max)"
          @click="upload"
        >
          <IconUpload :size="16" class="mr-2" aria-hidden="true" />{{ t('media.upload') }}
        </button>
        <button
          type="button"
          class="button is-small is-text"
          @click="open ? (open = false) : loadLibrary()"
        >
          {{ t('media.library') }}
        </button>
      </div>
    </fieldset>
    <p v-if="error" role="alert" class="help is-danger">{{ t(error) }}</p>
    <div v-if="open" class="mt-4">
      <p v-if="loading" role="status">{{ t('media.loading') }}</p>
      <p v-else-if="!library.length && !error">{{ t('media.empty') }}</p>
      <div class="media-grid">
        <button
          v-for="image in library"
          :key="image.id"
          type="button"
          class="media-library-item"
          :disabled="
            disabled ||
            uploading ||
            (max > 1 && modelValue.length >= max) ||
            modelValue.some((selected) => selected.id === image.id)
          "
          @click="select(image)"
        >
          <img
            :src="image.thumbnailUrl"
            :alt="image.alt"
            width="160"
            height="110"
            loading="lazy"
            decoding="async"
          /><span class="is-size-7">{{ image.alt }}</span>
        </button>
      </div>
      <div v-if="totalPages > 1" class="buttons are-small mt-3">
        <button
          type="button"
          class="button"
          :disabled="page === 0 || loading"
          @click="loadLibrary(page - 1)"
        >
          {{ t('journal.previous') }}</button
        ><button
          type="button"
          class="button"
          :disabled="page + 1 >= totalPages || loading"
          @click="loadLibrary(page + 1)"
        >
          {{ t('journal.next') }}
        </button>
      </div>
    </div>
  </section>
</template>
