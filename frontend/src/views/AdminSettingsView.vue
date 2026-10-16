<script setup>
import { computed, nextTick, onMounted, onUnmounted, ref, watch } from 'vue'
import { onBeforeRouteLeave } from 'vue-router'
import { useI18n } from 'vue-i18n'
import { IconDeviceFloppy, IconMail } from '../icons.js'
import { adminRequest, adminErrorKey } from '../admin-api'

const { t } = useI18n()
const settings = ref(null)
const saved = ref('')
const loading = ref(true)
const saving = ref(false)
const error = ref('')
const success = ref(false)
const errors = ref({})
const kind = ref('receipt')
const language = ref('en')
const sampleName = ref('Alex')
const preview = ref(null)
const previewError = ref('')
const previewing = ref(false)
const previewWidth = ref('desktop')
const selected = computed(() =>
  settings.value?.templates.find(
    (item) => item.kind === kind.value && item.language === language.value,
  ),
)
const dirty = computed(() => settings.value && JSON.stringify(settings.value) !== saved.value)
const fields = [
  { key: 'subject', max: 200 },
  { key: 'preheader', max: 250 },
  { key: 'heading', max: 200 },
  { key: 'body', max: 12000, rows: 11 },
  { key: 'footer', max: 1000, rows: 3 },
]
const tokens = computed(() => [
  'name',
  'email',
  'site_name',
  'reference',
  'date',
  ...(kind.value === 'owner' ? ['message'] : []),
])
let focused
let timer
let previewRequest
let loadRequest
let stopped = false

function failureDetails(failure) {
  error.value = failure.status === 409 ? 'emailSettings.conflict' : adminErrorKey(failure)
  errors.value = failure.details?.errors || {}
  const key = Object.keys(errors.value).find((key) => key.startsWith('templates['))
  const index = key?.match(/^templates\[(\d+)\]/)?.[1]
  if (index !== undefined && settings.value.templates[index]) {
    kind.value = settings.value.templates[index].kind
    language.value = settings.value.templates[index].language
  }
}
function fieldError(field) {
  const index = settings.value?.templates.indexOf(selected.value)
  return errors.value[`templates[${index}].${field}`]
}
async function load() {
  if (dirty.value && !window.confirm(t('admin.discard'))) return
  loading.value = true
  error.value = ''
  loadRequest?.abort()
  loadRequest = new AbortController()
  try {
    settings.value = await adminRequest('settings/email', { signal: loadRequest.signal })
    saved.value = JSON.stringify(settings.value)
    errors.value = {}
    success.value = false
  } catch (failure) {
    if (!stopped) error.value = adminErrorKey(failure)
  } finally {
    if (!stopped) loading.value = false
  }
}
async function save() {
  if (saving.value) return
  saving.value = true
  error.value = ''
  success.value = false
  errors.value = {}
  try {
    const result = await adminRequest('settings/email', {
      method: 'PUT',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify(settings.value),
    })
    settings.value = result
    saved.value = JSON.stringify(result)
    success.value = true
  } catch (failure) {
    failureDetails(failure)
  } finally {
    saving.value = false
  }
}
async function renderPreview() {
  if (!settings.value || stopped) return
  previewRequest?.abort()
  const request = new AbortController()
  previewRequest = request
  previewing.value = true
  preview.value = null
  previewError.value = ''
  try {
    const result = await adminRequest('settings/email/preview', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      signal: request.signal,
      body: JSON.stringify({
        settings: settings.value,
        kind: kind.value,
        language: language.value,
        name: sampleName.value,
      }),
    })
    if (!request.signal.aborted) preview.value = result
  } catch (failure) {
    if (!request.signal.aborted)
      previewError.value =
        failure.status === 400 ? 'emailSettings.previewInvalid' : adminErrorKey(failure)
  } finally {
    if (!request.signal.aborted) previewing.value = false
  }
}
function schedulePreview() {
  clearTimeout(timer)
  previewRequest?.abort()
  preview.value = null
  timer = setTimeout(renderPreview, 450)
}
function focusField(event, key) {
  focused = { element: event.target, key }
}
async function insertToken(token) {
  const key = token === 'message' ? 'body' : focused?.key || 'body'
  const element =
    focused?.key === key && focused.element.isConnected
      ? focused.element
      : document.getElementById('email-' + key)
  const value = selected.value[key]
  const start = element?.selectionStart ?? value.length
  const end = element?.selectionEnd ?? start
  const insertion = '{{' + token + '}}'
  const limit = fields.find((field) => field.key === key).max
  if (value.length - (end - start) + insertion.length > limit) return
  selected.value[key] = value.slice(0, start) + insertion + value.slice(end)
  await nextTick()
  element?.focus()
  element?.setSelectionRange(start + insertion.length, start + insertion.length)
}
function beforeUnload(event) {
  if (!dirty.value && !saving.value) return
  event.preventDefault()
  event.returnValue = ''
}
watch([settings, kind, language, sampleName], schedulePreview, { deep: true })
watch([kind, language], () => {
  focused = null
})
watch(dirty, (changed) => {
  if (changed) success.value = false
})
onBeforeRouteLeave(() => !saving.value && (!dirty.value || window.confirm(t('admin.discard'))))
onMounted(() => {
  window.addEventListener('beforeunload', beforeUnload)
  load()
})
onUnmounted(() => {
  stopped = true
  clearTimeout(timer)
  loadRequest?.abort()
  previewRequest?.abort()
  window.removeEventListener('beforeunload', beforeUnload)
})
</script>

<template>
  <main class="section email-settings">
    <div class="container">
      <p class="eyebrow mb-3">{{ t('emailSettings.label') }}</p>
      <div
        class="is-flex is-justify-content-space-between is-align-items-center is-flex-wrap-wrap mb-5"
      >
        <div>
          <h1 class="title is-2 mb-3">{{ t('emailSettings.heading') }}</h1>
          <p class="subtitle is-6">{{ t('emailSettings.description') }}</p>
        </div>
        <button
          v-if="settings"
          type="submit"
          form="email-settings-form"
          class="button is-primary"
          :disabled="saving || !dirty"
          :class="{ 'is-loading': saving }"
        >
          <span class="icon"><IconDeviceFloppy :size="18" aria-hidden="true" /></span>
          <span>{{ t('emailSettings.save') }}</span>
        </button>
      </div>
      <p v-if="error" role="alert" class="notification is-danger is-light">{{ t(error) }}</p>
      <p v-if="success" role="status" class="notification is-success is-light">
        {{ t('emailSettings.saved') }}
      </p>
      <p v-if="loading" role="status">{{ t('admin.loading') }}</p>
      <button
        v-if="!loading"
        type="button"
        class="button is-small mb-5"
        :disabled="saving"
        @click="load"
      >
        {{ t('emailSettings.reload') }}
      </button>
      <div v-if="settings" class="columns is-variable is-6">
        <div class="column is-6-widescreen">
          <form id="email-settings-form" @submit.prevent="save">
            <fieldset :disabled="saving" class="box">
              <legend class="is-sr-only">{{ t('emailSettings.brand') }}</legend>
              <h2 class="title is-5">{{ t('emailSettings.brand') }}</h2>
              <div class="columns">
                <div class="column">
                  <label class="label" for="email-brand">{{ t('emailSettings.brandName') }}</label>
                  <input
                    id="email-brand"
                    v-model="settings.brandName"
                    class="input"
                    maxlength="80"
                    required
                  />
                  <p v-if="errors.brandName" class="help is-danger">{{ errors.brandName }}</p>
                </div>
                <div class="column is-narrow">
                  <label class="label" for="email-color">{{ t('emailSettings.accent') }}</label>
                  <input
                    id="email-color"
                    v-model="settings.accentColor"
                    class="input email-color"
                    type="color"
                    required
                  />
                  <p v-if="errors.accentColor" class="help is-danger">{{ errors.accentColor }}</p>
                </div>
              </div>
              <p class="help">{{ t('emailSettings.brandHint') }}</p>
            </fieldset>
            <fieldset :disabled="saving" class="box">
              <legend class="is-sr-only">{{ t('emailSettings.content') }}</legend>
              <h2 class="title is-5">
                <IconMail :size="20" aria-hidden="true" /> {{ t('emailSettings.content') }}
              </h2>
              <div class="field">
                <label class="label" for="email-type">{{ t('emailSettings.type') }}</label>
                <div class="select is-fullwidth">
                  <select id="email-type" v-model="kind">
                    <option value="receipt">{{ t('emailSettings.receipt') }}</option>
                    <option value="owner">{{ t('emailSettings.owner') }}</option>
                  </select>
                </div>
                <p class="help">{{ t('emailSettings.' + kind + 'Hint') }}</p>
              </div>
              <div
                class="buttons has-addons mt-4"
                role="group"
                :aria-label="t('emailSettings.language')"
              >
                <button
                  v-for="lang in ['en', 'nl']"
                  :key="lang"
                  type="button"
                  class="button is-small"
                  :class="{ 'is-primary': language === lang }"
                  :aria-pressed="language === lang"
                  @click="language = lang"
                >
                  {{ lang === 'en' ? 'English' : 'Nederlands' }}
                </button>
              </div>
              <p class="help mb-5">{{ t('emailSettings.languageHint') }}</p>
              <div class="email-placeholders mb-5">
                <p class="label mb-2">{{ t('emailSettings.placeholders') }}</p>
                <p class="help mb-3">{{ t('emailSettings.placeholderHint') }}</p>
                <div class="buttons are-small">
                  <button
                    v-for="token in tokens"
                    :key="token"
                    type="button"
                    class="button"
                    :title="t('emailSettings.tokens.' + token)"
                    @mousedown.prevent
                    @click="insertToken(token)"
                  >
                    <code v-text="'{{' + token + '}}'"></code>
                  </button>
                </div>
              </div>
              <div v-for="field in fields" :key="field.key" class="field">
                <label class="label" :for="'email-' + field.key">{{
                  t('emailSettings.fields.' + field.key)
                }}</label>
                <textarea
                  v-if="field.rows"
                  :id="'email-' + field.key"
                  v-model="selected[field.key]"
                  class="textarea"
                  :rows="field.rows"
                  :maxlength="field.max"
                  :lang="language"
                  required
                  :aria-invalid="fieldError(field.key) ? true : undefined"
                  :aria-describedby="fieldError(field.key) ? 'email-error-' + field.key : undefined"
                  @focus="focusField($event, field.key)"
                ></textarea>
                <input
                  v-else
                  :id="'email-' + field.key"
                  v-model="selected[field.key]"
                  class="input"
                  :maxlength="field.max"
                  :lang="language"
                  required
                  :aria-invalid="fieldError(field.key) ? true : undefined"
                  :aria-describedby="fieldError(field.key) ? 'email-error-' + field.key : undefined"
                  @focus="focusField($event, field.key)"
                />
                <p
                  v-if="fieldError(field.key)"
                  :id="'email-error-' + field.key"
                  class="help is-danger"
                >
                  {{ fieldError(field.key) }}
                </p>
              </div>
              <p v-if="errors.templates" class="help is-danger">{{ errors.templates }}</p>
              <p class="help mt-4">{{ t('emailSettings.textHint') }}</p>
            </fieldset>
          </form>
        </div>
        <div class="column is-6-widescreen">
          <section class="box email-preview" :aria-label="t('emailSettings.preview')">
            <div
              class="is-flex is-justify-content-space-between is-align-items-center is-flex-wrap-wrap mb-4"
            >
              <h2 class="title is-5 mb-2">{{ t('emailSettings.preview') }}</h2>
              <div
                class="buttons has-addons are-small mb-2"
                role="group"
                :aria-label="t('emailSettings.previewWidth')"
              >
                <button
                  v-for="width in ['desktop', 'mobile']"
                  :key="width"
                  type="button"
                  class="button"
                  :class="{ 'is-primary': previewWidth === width }"
                  :aria-pressed="previewWidth === width"
                  @click="previewWidth = width"
                >
                  {{ t('emailSettings.' + width) }}
                </button>
              </div>
            </div>
            <label class="label" for="email-sample-name">{{ t('emailSettings.sampleName') }}</label>
            <input id="email-sample-name" v-model="sampleName" class="input mb-3" maxlength="100" />
            <p class="help mb-4">{{ t('emailSettings.previewHint') }}</p>
            <p v-if="previewError" role="status" class="notification is-warning is-light">
              {{ t(previewError) }}
            </p>
            <p v-else-if="!preview || previewing" role="status">
              {{ t('emailSettings.previewLoading') }}
            </p>
            <template v-else>
              <p class="is-size-7 mb-3">
                <strong>{{ t('emailSettings.fields.subject') }}:</strong> {{ preview.subject }}
              </p>
              <iframe
                :srcdoc="preview.html"
                sandbox=""
                referrerpolicy="no-referrer"
                :title="t('emailSettings.preview')"
                class="email-preview-frame"
                :class="{ 'is-mobile': previewWidth === 'mobile' }"
              ></iframe>
              <details class="mt-4">
                <summary>{{ t('emailSettings.plainText') }}</summary>
                <pre class="email-plain-text mt-3">{{ preview.text }}</pre>
              </details>
            </template>
          </section>
        </div>
      </div>
    </div>
  </main>
</template>

<style scoped>
.email-settings .container {
  max-width: 1500px;
}
.email-settings fieldset {
  min-width: 0;
}
.email-settings .subtitle {
  max-width: 650px;
  line-height: 1.6;
}
.email-settings .input,
.email-settings .textarea {
  width: 100%;
}
.email-settings .email-color {
  width: 90px;
  padding: 0.35rem;
}
.email-placeholders {
  padding: 1rem;
  border: 1px solid var(--site-border);
  border-radius: 10px;
}
.email-placeholders code {
  background: transparent;
  color: inherit;
  padding: 0;
}
.email-preview {
  position: sticky;
  top: 1.5rem;
}
.email-preview-frame {
  display: block;
  width: 100%;
  height: 760px;
  border: 1px solid #dce5ea;
  background: #edf1f3;
  border-radius: 10px;
}
.email-preview-frame.is-mobile {
  max-width: 375px;
  margin-inline: auto;
}
.email-plain-text {
  white-space: pre-wrap;
  overflow-wrap: anywhere;
}
@media (max-width: 1215px) {
  .email-preview {
    position: static;
  }
}
@media (max-width: 600px) {
  .email-preview-frame {
    height: 680px;
  }
}
</style>
