<script setup>
import { ref, onUnmounted } from 'vue'
import { useI18n } from 'vue-i18n'
import { IconUpload, IconX, IconArrowUp } from '../icons.js'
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
const uploads = ref([])
const retrying = ref(new Set())
const pollError = ref('')
let timer
let stopped = false
let pollRequest

function ready(image) {
  return !image.processingStatus || image.processingStatus === 'READY'
}
function queuedIds() {
  return [
    ...new Set(
      [...uploads.value, ...(open.value ? library.value : [])]
        .filter((image) => image.processingStatus === 'QUEUED')
        .map((image) => image.id),
    ),
  ]
}
function schedule(delay = 2000) {
  clearTimeout(timer)
  if (!stopped && queuedIds().length) timer = setTimeout(refreshProcessing, delay)
}
async function refreshProcessing() {
  const ids = queuedIds().slice(0, 40)
  if (!ids.length || stopped) return
  pollRequest?.abort()
  const current = new AbortController()
  pollRequest = current
  let delay = 2000
  try {
    const data = await adminRequest(`images/status?ids=${ids.join(',')}`, {
      signal: current.signal,
    })
    if (stopped || current.signal.aborted) return
    const byId = new Map(data.map((image) => [image.id, image]))
    uploads.value = uploads.value.map((image) => byId.get(image.id) || image)
    library.value = library.value.map((image) => byId.get(image.id) || image)
    pollError.value = ''
  } catch (failure) {
    if (stopped || current.signal.aborted) return
    pollError.value = adminErrorKey(failure)
    if ([401, 403].includes(failure.status)) return
    delay = 5000
  }
  schedule(delay)
}
async function retry(image) {
  if (retrying.value.has(image.id)) return
  retrying.value.add(image.id)
  try {
    const updated = await adminRequest(`images/${image.id}/retry`, { method: 'POST' })
    uploads.value = uploads.value.map((item) => (item.id === image.id ? updated : item))
    library.value = library.value.map((item) => (item.id === image.id ? updated : item))
    error.value = ''
    schedule()
  } catch (failure) {
    error.value = adminErrorKey(failure)
  } finally {
    retrying.value.delete(image.id)
  }
}
function useUpload(image) {
  select(image)
  uploads.value = uploads.value.filter((item) => item.id !== image.id)
}
onUnmounted(() => {
  stopped = true
  clearTimeout(timer)
  pollRequest?.abort()
})

function select(image) {
  if (!ready(image) || props.disabled) return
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
    if (ready(image)) select(image)
    else uploads.value.unshift(image)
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
    schedule()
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
    schedule()
  }
}
</script>

<template>
  <section class="media-picker mt-5">
    <h3 class="label">{{ t('media.images') }}</h3>
    <p class="help mb-4">{{ max === 1 ? t('media.coverHint') : t('media.galleryHint') }}</p>
    <div v-if="uploads.length" class="mb-4">
      <h4 class="label is-size-7">{{ t('media.newUploads') }}</h4>
      <article v-for="image in uploads" :key="image.id" class="box mb-3">
        <p class="is-size-7 mb-2">{{ image.alt }}</p>
        <p v-if="image.processingStatus === 'QUEUED'" role="status" class="help">
          {{ t('media.processing') }}
        </p>
        <template v-else-if="image.processingStatus === 'FAILED'">
          <p role="alert" class="help is-danger">{{ t('media.failed') }}</p>
          <button
            type="button"
            class="button is-small mt-2"
            :disabled="disabled || retrying.has(image.id)"
            @click="retry(image)"
          >
            {{ t('common.retry') }}
          </button>
        </template>
        <template v-else>
          <img
            :src="image.thumbnailUrl"
            :alt="image.alt"
            width="160"
            height="110"
            decoding="async"
          />
          <p class="help mb-2">{{ t('media.ready') }}</p>
          <button
            type="button"
            class="button is-small"
            :disabled="disabled || (max > 1 && modelValue.length >= max)"
            @click="useUpload(image)"
          >
            {{ t('media.useImage') }}
          </button>
        </template>
      </article>
    </div>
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
    <p v-if="pollError" role="alert" class="help is-danger">{{ t(pollError) }}</p>
    <div v-if="open" class="mt-4">
      <p v-if="loading" role="status">{{ t('media.loading') }}</p>
      <p v-else-if="!library.length && !error">{{ t('media.empty') }}</p>
      <div class="media-grid">
        <div v-for="image in library" :key="image.id">
          <button
            type="button"
            class="media-library-item"
            :disabled="
              disabled ||
              !ready(image) ||
              uploading ||
              (max > 1 && modelValue.length >= max) ||
              modelValue.some((selected) => selected.id === image.id)
            "
            @click="select(image)"
          >
            <img
              v-if="ready(image)"
              :src="image.thumbnailUrl"
              :alt="image.alt"
              width="160"
              height="110"
              loading="lazy"
              decoding="async"
            /><span v-else class="help">{{
              t(image.processingStatus === 'FAILED' ? 'media.failed' : 'media.processing')
            }}</span>
            <span class="is-size-7">{{ image.alt }}</span>
          </button>
          <button
            v-if="image.processingStatus === 'FAILED'"
            type="button"
            class="button is-small mt-2"
            :disabled="disabled || retrying.has(image.id)"
            @click="retry(image)"
          >
            {{ t('common.retry') }}
          </button>
        </div>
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
