<script setup>
import { computed, defineAsyncComponent, onMounted, onUnmounted, reactive, ref } from 'vue'
import { onBeforeRouteLeave, useRouter } from 'vue-router'
import { useI18n } from 'vue-i18n'
import { IconPlus, IconDeviceFloppy, IconTrash, IconLogout } from '../icons.js'
import { adminRequest, adminErrorKey } from '../admin-api'
import MediaPicker from '../components/MediaPicker.vue'
import { publicationTime } from '../journal-publishing'

const JournalEditor = defineAsyncComponent(() => import('../components/JournalEditor.vue'))
const JournalHistory = defineAsyncComponent(() => import('../components/JournalHistory.vue'))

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
const inlineUploading = ref(false)
const version = ref(null)
const scheduledAt = ref(null)
const publishedRevisionId = ref(null)
const scheduledRevisionId = ref(null)
const scheduleInput = ref('')
const history = ref(false)
const historyGeneration = ref(0)
const loadingEntry = ref(false)
const editing = ref(false)
const selectedId = ref(null)
const language = ref('en')
const preview = ref(false)
const error = ref('')
const success = ref('')
const errors = ref({})
const entryForm = ref(null)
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
const busy = computed(
  () => saving.value || uploading.value || inlineUploading.value || loadingEntry.value,
)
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
  error.value =
    failure.details?.code === 'stale_revision'
      ? 'workflow.stale'
      : failure.status === 409
        ? 'journal.duplicateSlug'
        : adminErrorKey(failure)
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
    apply(data)
    history.value = false
    language.value = 'en'
    preview.value = false
    editing.value = true
  } catch (failure) {
    failed(failure)
  } finally {
    loadingEntry.value = false
  }
}
function apply(data) {
  Object.assign(form, empty())
  if (data) {
    for (const field of ['slug', 'title', 'summary', 'body', 'titleNl', 'summaryNl', 'bodyNl'])
      form[field] = data[field] || ''
    form.published = data.published
    form.images = data.cover ? [data.cover] : []
  }
  selectedId.value = data?.id ?? null
  version.value = data?.version ?? null
  scheduledAt.value = data?.scheduledAt ?? null
  publishedRevisionId.value = data?.publishedRevisionId ?? null
  scheduledRevisionId.value = data?.scheduledRevisionId ?? null
  savedForm.value = JSON.stringify(form)
  scheduleInput.value = ''
  historyGeneration.value++
}
async function action(path, successKey, revisionId = null) {
  if (busy.value || !canDiscard()) return
  if (path === 'unpublish' && !window.confirm(t('workflow.confirmUnpublish'))) return
  saving.value = true
  error.value = ''
  success.value = ''
  try {
    const data = await adminRequest(
      `journal/${selectedId.value}/${path}${revisionId === null ? '' : `/${revisionId}`}`,
      {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ version: version.value }),
      },
    )
    apply(data)
    success.value = successKey
    await load()
  } catch (failure) {
    failed(failure)
  } finally {
    saving.value = false
  }
}
async function save(mode = 'draft') {
  if (busy.value) return
  if (!entryForm.value.reportValidity()) return
  const publishAt = mode === 'schedule' ? publicationTime(scheduleInput.value) : null
  if (mode === 'schedule' && !publishAt) {
    error.value = 'workflow.futureTime'
    return
  }
  if (!form.body.trim()) {
    errors.value = { body: t('admin.validation') }
    language.value = 'en'
    return
  }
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
        body: JSON.stringify({
          ...content,
          coverId: images[0]?.id ?? null,
          published: mode === 'publish',
          version: version.value,
          publishAt,
        }),
      },
    )
    apply(data)
    const summary = {
      id: data.id,
      title: data.title,
      slug: data.slug,
      published: data.published,
      scheduledAt: data.scheduledAt,
    }
    const index = entries.value.findIndex((entry) => entry.id === data.id)
    if (index >= 0) entries.value[index] = summary
    else {
      await load(0)
    }
    success.value =
      mode === 'publish'
        ? 'journal.savedPublished'
        : mode === 'schedule'
          ? 'workflow.savedScheduled'
          : 'workflow.savedDraft'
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
    await adminRequest(`journal/${selectedId.value}?version=${version.value}`, { method: 'DELETE' })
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
  if (dirty.value || busy.value) {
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
    <div class="container journal-workspace">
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
        <button
          v-if="error === 'workflow.stale'"
          type="button"
          class="button is-small ml-2"
          :disabled="busy"
          @click="edit(selectedId)"
        >
          {{ t('common.retry') }}
        </button>
        <a v-if="error === 'admin.expired'" href="/admin/login" target="_blank" rel="noopener">{{
          t('admin.login')
        }}</a
        ><button v-if="!editing" type="button" class="button is-small is-text" @click="load()">
          {{ t('common.retry') }}
        </button>
      </div>
      <div class="journal-workspace-grid">
        <aside class="journal-entry-list">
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
                  entry.scheduledAt
                    ? t('workflow.scheduled')
                    : entry.published
                      ? t('journal.published')
                      : t('journal.draft')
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
        <section class="journal-entry-editor">
          <p v-if="loadingEntry" role="status">{{ t('journal.loading') }}</p>
          <div v-else-if="!editing" class="box admin-card">
            <h2 class="title is-4">{{ t('journal.editorHeading') }}</h2>
            <p>{{ t('journal.choose') }}</p>
          </div>
          <form
            v-else
            ref="entryForm"
            class="box admin-card"
            :aria-busy="busy"
            @submit.prevent="save()"
          >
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
                  <JournalEditor
                    v-if="field.key === 'body'"
                    :id="'entry-' + key(field)"
                    :key="selectedId + '-' + language"
                    v-model="form[key(field)]"
                    :language="language"
                    :disabled="busy"
                    @busy="inlineUploading = $event"
                  />
                  <input
                    v-else-if="!field.rows"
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
              <div class="notification is-light mt-5">
                <p class="has-text-weight-semibold">
                  {{ form.published ? t('journal.published') : t('journal.draft') }}
                </p>
                <p class="help">{{ t('workflow.draftHint') }}</p>
                <p v-if="scheduledAt" class="mt-2">
                  {{
                    t('workflow.scheduledFor', {
                      date: new Date(scheduledAt).toLocaleString(locale),
                    })
                  }}
                </p>
              </div>
              <div class="field">
                <label class="label" for="publication-time">{{ t('workflow.scheduleAt') }}</label>
                <input
                  id="publication-time"
                  v-model="scheduleInput"
                  class="input"
                  type="datetime-local"
                  aria-describedby="schedule-help"
                />
                <p id="schedule-help" class="help">{{ t('workflow.scheduleHint') }}</p>
              </div>
            </fieldset>
            <MediaPicker
              :key="selectedId ?? 'new'"
              v-model="form.images"
              :max="1"
              :disabled="busy"
              @busy="uploading = $event"
            />
            <div class="buttons mt-6">
              <button class="button is-primary" :class="{ 'is-loading': saving }" :disabled="busy">
                <IconDeviceFloppy :size="18" class="mr-2" aria-hidden="true" />{{
                  t('workflow.saveDraft')
                }}
              </button>
              <button
                type="button"
                class="button is-success"
                :disabled="busy"
                @click="save('publish')"
              >
                {{ t('workflow.publishNow') }}
              </button>
              <button
                type="button"
                class="button is-info is-outlined"
                :disabled="busy || !scheduleInput"
                @click="save('schedule')"
              >
                {{ t('workflow.schedule') }}
              </button>
              <button
                v-if="scheduledAt"
                type="button"
                class="button"
                :disabled="busy"
                @click="action('cancel-schedule', 'workflow.cancelled')"
              >
                {{ t('workflow.cancelSchedule') }}
              </button>
              <button
                v-if="form.published"
                type="button"
                class="button"
                :disabled="busy"
                @click="action('unpublish', 'workflow.unpublished')"
              >
                {{ t('workflow.unpublish') }}
              </button>
              <button
                v-if="selectedId !== null"
                type="button"
                class="button is-danger is-outlined"
                :disabled="busy"
                @click="remove"
              >
                <IconTrash :size="18" class="mr-2" aria-hidden="true" />{{ t('admin.delete') }}
              </button>
            </div>
            <button
              v-if="selectedId !== null"
              type="button"
              class="button is-text"
              :disabled="busy"
              :aria-expanded="history"
              @click="history = !history"
            >
              {{ t('workflow.history') }}
            </button>
            <JournalHistory
              v-if="history && selectedId !== null"
              :key="selectedId + '-' + historyGeneration"
              :entry-id="selectedId"
              :draft="form"
              :disabled="busy"
              :published-revision-id="publishedRevisionId"
              :scheduled-revision-id="scheduledRevisionId"
              @restore="action('restore', 'workflow.restored', $event)"
            />
          </form>
        </section>
      </div>
    </div>
  </main>
</template>

<style scoped>
.journal-workspace {
  max-width: 1600px;
}
.journal-workspace-grid {
  display: grid;
  grid-template-columns: 220px minmax(0, 1fr);
  gap: 2rem;
}
.journal-entry-editor {
  min-width: 0;
}
@media (max-width: 1100px) {
  .journal-workspace-grid {
    grid-template-columns: minmax(0, 1fr);
  }
  .journal-entry-list .admin-project-list {
    max-height: 240px;
    overflow-y: auto;
  }
}
</style>
