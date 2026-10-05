<script setup>
import { computed, defineAsyncComponent, onMounted, onUnmounted, reactive, ref } from 'vue'
import { onBeforeRouteLeave, useRouter } from 'vue-router'
import { useI18n } from 'vue-i18n'
import { IconPlus, IconDeviceFloppy, IconTrash, IconLogout } from '@tabler/icons-vue'
import { adminRequest, adminErrorKey } from '../admin-api'
import MediaPicker from '../components/MediaPicker.vue'

const MarkdownContent = defineAsyncComponent(() => import('../components/MarkdownContent.vue'))
const { t, locale } = useI18n()
const router = useRouter()
let leavingAfterLogout = false
const entries = ref([])
const page = ref(0)
const pages = ref(0)
const loading = ref(true)
const saving = ref(false)
const uploading = ref(false)
const loadingEntry = ref(false)
const editing = ref(false)
const selectedId = ref(null)
const language = ref('en')
const preview = ref(false)
const error = ref('')
const success = ref('')
const errors = ref({})
const empty = () => ({
  slug: '',
  title: '',
  summary: '',
  body: '',
  titleNl: '',
  summaryNl: '',
  bodyNl: '',
  published: false,
  images: [],
})
const form = reactive(empty())
const savedForm = ref(JSON.stringify(form))
const dirty = computed(() => editing.value && JSON.stringify(form) !== savedForm.value)
const busy = computed(() => saving.value || uploading.value || loadingEntry.value)
const fields = [
  { key: 'title', max: 255, rows: 0 },
  { key: 'summary', max: 2000, rows: 3 },
  { key: 'body', max: 100000, rows: 18 },
]
function key(field) {
  return field.key + (language.value === 'nl' ? 'Nl' : '')
}
function canDiscard() {
  return !dirty.value || window.confirm(t('admin.discard'))
}
function failed(failure) {
  error.value = failure.status === 409 ? 'journal.duplicateSlug' : adminErrorKey(failure)
  errors.value = failure.details?.errors || {}
  if (Object.keys(errors.value).some((field) => ['title', 'summary', 'body'].includes(field)))
    language.value = 'en'
  else if (Object.keys(errors.value).some((field) => field.endsWith('Nl'))) language.value = 'nl'
}
async function load(next = page.value) {
  loading.value = true
  error.value = ''
  try {
    const data = await adminRequest(`journal?page=${next}`)
    entries.value = data.items
    page.value = data.page
    pages.value = data.totalPages
  } catch (failure) {
    failed(failure)
  } finally {
    loading.value = false
  }
}
async function edit(id = null) {
  if (busy.value || !canDiscard()) return
  loadingEntry.value = true
  error.value = ''
  success.value = ''
  errors.value = {}
  try {
    const data = id === null ? null : await adminRequest(`journal/${id}`)
    Object.assign(form, empty())
    if (data) {
      for (const field of ['slug', 'title', 'summary', 'body', 'titleNl', 'summaryNl', 'bodyNl'])
        form[field] = data[field] || ''
      form.published = data.published
      form.images = data.cover ? [data.cover] : []
    }
    selectedId.value = id
    savedForm.value = JSON.stringify(form)
    language.value = 'en'
    preview.value = false
    editing.value = true
  } catch (failure) {
    failed(failure)
  } finally {
    loadingEntry.value = false
  }
}
async function save() {
  if (busy.value) return
  saving.value = true
  error.value = ''
  success.value = ''
  errors.value = {}
  try {
    const { images, ...content } = form
    const data = await adminRequest(
      selectedId.value === null ? 'journal' : `journal/${selectedId.value}`,
      {
        method: selectedId.value === null ? 'POST' : 'PUT',
        headers: { 'Content-Type': 'application/json', 'Accept-Language': locale.value },
        body: JSON.stringify({ ...content, coverId: images[0]?.id ?? null }),
      },
    )
    selectedId.value = data.id
    savedForm.value = JSON.stringify(form)
    const summary = { id: data.id, title: data.title, slug: data.slug, published: data.published }
    const index = entries.value.findIndex((entry) => entry.id === data.id)
    if (index >= 0) entries.value[index] = summary
    else {
      await load(0)
    }
    success.value = data.published ? 'journal.savedPublished' : 'journal.savedDraft'
  } catch (failure) {
    failed(failure)
  } finally {
    saving.value = false
  }
}
async function remove() {
  if (busy.value || !window.confirm(t('admin.confirmDelete', { title: form.title }))) return
  saving.value = true
  try {
    await adminRequest(`journal/${selectedId.value}`, { method: 'DELETE' })
    editing.value = false
    await load(page.value)
    if (!entries.value.length && page.value > 0) await load(page.value - 1)
    success.value = 'journal.deleted'
  } catch (failure) {
    failed(failure)
  } finally {
    saving.value = false
  }
}
function warn(event) {
  if (dirty.value) {
    event.preventDefault()
    event.returnValue = ''
  }
}
async function logout() {
  if (busy.value || !canDiscard()) return
  try {
    await adminRequest('logout', { method: 'POST' })
    leavingAfterLogout = true
    await router.replace({ name: 'admin-login' })
  } catch (failure) {
    failed(failure)
  }
}
onBeforeRouteLeave(() => !busy.value && (leavingAfterLogout || canDiscard()))
onMounted(() => {
  load()
  window.addEventListener('beforeunload', warn)
})
onUnmounted(() => window.removeEventListener('beforeunload', warn))
</script>

<template>
  <main class="section">
    <div class="container is-max-desktop">
      <div
        class="is-flex is-justify-content-space-between is-align-items-center is-flex-wrap-wrap mb-6"
      >
        <div>
          <p class="eyebrow mb-3">{{ t('admin.private') }}</p>
          <h1 class="title is-2 mb-0">{{ t('journal.adminHeading') }}</h1>
        </div>
        <button type="button" class="button is-text" :disabled="busy" @click="logout">
          <IconLogout :size="18" class="mr-2" aria-hidden="true" />{{ t('admin.logout') }}
        </button>
      </div>
      <p v-if="success" class="notification is-success is-light" role="status">{{ t(success) }}</p>
      <div v-if="error" class="notification is-danger is-light" role="alert">
        {{ t(error) }}
        <a v-if="error === 'admin.expired'" href="/admin/login" target="_blank" rel="noopener">{{
          t('admin.login')
        }}</a
        ><button v-if="!editing" type="button" class="button is-small is-text" @click="load()">
          {{ t('common.retry') }}
        </button>
      </div>
      <div class="columns is-variable is-6">
        <aside class="column is-one-third">
          <button
            type="button"
            class="button is-primary is-fullwidth mb-5"
            :disabled="busy || loading"
            @click="edit()"
          >
            <IconPlus :size="18" class="mr-2" aria-hidden="true" />{{ t('journal.newEntry') }}
          </button>
          <p v-if="loading" role="status">{{ t('journal.loading') }}</p>
          <p v-else-if="!entries.length && !error">{{ t('journal.adminEmpty') }}</p>
          <ul class="admin-project-list">
            <li v-for="entry in entries" :key="entry.id">
              <button
                type="button"
                class="admin-project-item"
                :class="{ 'is-active': editing && selectedId === entry.id }"
                :disabled="busy"
                @click="edit(entry.id)"
              >
                <span class="has-text-weight-semibold">{{ entry.title }}</span
                ><span class="is-size-7">{{
                  entry.published ? t('journal.published') : t('journal.draft')
                }}</span>
              </button>
            </li>
          </ul>
          <div v-if="pages > 1" class="buttons are-small mt-4">
            <button
              type="button"
              class="button"
              :disabled="busy || loading || page === 0"
              @click="load(page - 1)"
            >
              {{ t('journal.previous') }}</button
            ><button
              type="button"
              class="button"
              :disabled="busy || loading || page + 1 >= pages"
              @click="load(page + 1)"
            >
              {{ t('journal.next') }}
            </button>
          </div>
        </aside>
        <section class="column">
          <p v-if="loadingEntry" role="status">{{ t('journal.loading') }}</p>
          <div v-else-if="!editing" class="box admin-card">
            <h2 class="title is-4">{{ t('journal.editorHeading') }}</h2>
            <p>{{ t('journal.choose') }}</p>
          </div>
          <form v-else class="box admin-card" :aria-busy="busy" @submit.prevent="save">
            <h2 class="title is-4">
              {{ selectedId === null ? t('journal.newEntry') : t('journal.editEntry') }}
            </h2>
            <fieldset :disabled="busy">
              <legend class="is-sr-only">{{ t('journal.editEntry') }}</legend>
              <div class="field">
                <label class="label" for="entry-slug">{{ t('journal.slug') }}</label>
                <div class="control">
                  <input
                    id="entry-slug"
                    v-model="form.slug"
                    class="input"
                    maxlength="160"
                    pattern="[a-z0-9]+(-[a-z0-9]+)*"
                    required
                    aria-describedby="slug-help"
                  />
                </div>
                <p id="slug-help" class="help">{{ t('journal.slugHint') }}</p>
                <p v-if="errors.slug" class="help is-danger">{{ errors.slug }}</p>
              </div>
              <div class="buttons are-small mt-5">
                <button
                  type="button"
                  class="button"
                  :class="{ 'is-primary': language === 'en' }"
                  :aria-pressed="language === 'en'"
                  @click="language = 'en'"
                >
                  English</button
                ><button
                  type="button"
                  class="button"
                  :class="{ 'is-primary': language === 'nl' }"
                  :aria-pressed="language === 'nl'"
                  @click="language = 'nl'"
                >
                  Nederlands
                </button>
              </div>
              <p class="help mb-5">{{ t('journal.translationHint') }}</p>
              <div v-for="field in fields" :key="key(field)" class="field">
                <label class="label" :for="'entry-' + key(field)"
                  >{{ t('journal.' + field.key) }}
                  <span class="is-size-7">{{ language.toUpperCase() }}</span></label
                >
                <div class="control">
                  <input
                    v-if="!field.rows"
                    :id="'entry-' + key(field)"
                    v-model="form[key(field)]"
                    class="input"
                    :maxlength="field.max"
                    :lang="language"
                    :required="language === 'en'"
                    :aria-invalid="errors[key(field)] ? true : undefined"
                  /><textarea
                    v-else
                    :id="'entry-' + key(field)"
                    v-model="form[key(field)]"
                    :class="['textarea', { 'markdown-editor': field.key === 'body' }]"
                    :maxlength="field.max"
                    :rows="field.rows"
                    :lang="language"
                    :required="language === 'en'"
                    :aria-invalid="errors[key(field)] ? true : undefined"
                  ></textarea>
                </div>
                <p v-if="errors[key(field)]" class="help is-danger">{{ errors[key(field)] }}</p>
              </div>
              <p class="help mb-3">{{ t('journal.markdownHint') }}</p>
              <button
                type="button"
                class="button is-small is-text mb-4"
                :aria-expanded="preview"
                @click="preview = !preview"
              >
                {{ t('journal.preview') }}
              </button>
              <MarkdownContent
                v-if="preview"
                :text="form[key({ key: 'body' })]"
                class="box admin-card"
              />
              <label class="checkbox mt-4"
                ><input v-model="form.published" type="checkbox" />
                {{ t('journal.publish') }}</label
              >
              <p class="help mb-4">{{ t('journal.publishHint') }}</p>
            </fieldset>
            <MediaPicker
              v-model="form.images"
              :max="1"
              :disabled="saving"
              @busy="uploading = $event"
            />
            <div class="buttons mt-6">
              <button class="button is-primary" :class="{ 'is-loading': saving }" :disabled="busy">
                <IconDeviceFloppy :size="18" class="mr-2" aria-hidden="true" />{{
                  t('journal.save')
                }}</button
              ><button
                v-if="selectedId !== null"
                type="button"
                class="button is-danger is-outlined"
                :disabled="busy"
                @click="remove"
              >
                <IconTrash :size="18" class="mr-2" aria-hidden="true" />{{ t('admin.delete') }}
              </button>
            </div>
          </form>
        </section>
      </div>
    </div>
  </main>
</template>
