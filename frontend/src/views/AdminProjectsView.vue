<script setup>
import { onMounted, onUnmounted, computed, ref, reactive } from 'vue'
import { onBeforeRouteLeave, useRouter } from 'vue-router'
import { useI18n } from 'vue-i18n'
import { IconPlus, IconLogout, IconDeviceFloppy, IconTrash } from '../icons.js'
import { adminRequest, adminErrorKey } from '../admin-api'
import MediaPicker from '../components/MediaPicker.vue'

const { t, locale } = useI18n()
const router = useRouter()
const projects = ref([])
const loading = ref(true)
const saving = ref(false)
const uploading = ref(false)
const error = ref('')
const success = ref('')
const errors = ref({})
const selectedId = ref(null)
const editing = ref(false)
const language = ref('en')
const fields = [
  { key: 'title', max: 255, rows: 0, required: true },
  { key: 'description', max: 10000, rows: 3, required: true },
  { key: 'challenge', max: 20000, rows: 5 },
  { key: 'approach', max: 20000, rows: 5 },
  { key: 'outcome', max: 20000, rows: 5 },
]
const empty = () => ({
  title: '',
  description: '',
  technologiesText: '',
  challenge: '',
  approach: '',
  outcome: '',
  titleNl: '',
  descriptionNl: '',
  challengeNl: '',
  approachNl: '',
  outcomeNl: '',
  images: [],
})
const form = reactive(empty())
const savedForm = ref(JSON.stringify(form))
const dirty = computed(() => editing.value && JSON.stringify(form) !== savedForm.value)
let leavingAfterLogout = false
function canDiscard() {
  return !dirty.value || window.confirm(t('admin.discard'))
}
function fieldKey(field) {
  return field.key + (language.value === 'nl' ? 'Nl' : '')
}

function edit(project) {
  if (uploading.value || saving.value) return
  if (!canDiscard()) return
  selectedId.value = project?.id ?? null
  Object.assign(form, empty())
  if (project) {
    for (const key of Object.keys(empty())) form[key] = project[key] ?? ''
    form.technologiesText = project.technologies.join(', ')
    form.images = project.images || []
  }
  savedForm.value = JSON.stringify(form)
  editing.value = true
  language.value = 'en'
  error.value = ''
  success.value = ''
  errors.value = {}
}

async function handleFailure(failure) {
  error.value = adminErrorKey(failure)
  errors.value = failure.details?.errors || {}
  const invalidFields = Object.keys(errors.value)
  if (invalidFields.some((key) => fields.some((field) => field.key === key))) language.value = 'en'
  else if (invalidFields.some((key) => key.endsWith('Nl'))) language.value = 'nl'
}

async function load() {
  loading.value = true
  error.value = ''
  try {
    projects.value = await adminRequest('projects')
  } catch (failure) {
    await handleFailure(failure)
  } finally {
    loading.value = false
  }
}

async function save() {
  if (saving.value || uploading.value) return
  saving.value = true
  error.value = ''
  success.value = ''
  errors.value = {}
  const { technologiesText, images, ...content } = form
  try {
    const saved = await adminRequest(
      selectedId.value === null ? 'projects' : `projects/${selectedId.value}`,
      {
        method: selectedId.value === null ? 'POST' : 'PUT',
        headers: { 'Content-Type': 'application/json', 'Accept-Language': locale.value },
        body: JSON.stringify({
          ...content,
          imageIds: images.map((image) => image.id),
          technologies: technologiesText
            .split(',')
            .map((value) => value.trim())
            .filter(Boolean),
        }),
      },
    )
    selectedId.value = saved.id
    const index = projects.value.findIndex((project) => project.id === saved.id)
    if (index === -1) projects.value.push(saved)
    else projects.value[index] = saved
    success.value = 'admin.saved'
    savedForm.value = JSON.stringify(form)
  } catch (failure) {
    await handleFailure(failure)
  } finally {
    saving.value = false
  }
}

async function remove() {
  if (
    saving.value ||
    uploading.value ||
    !window.confirm(t('admin.confirmDelete', { title: form.title }))
  )
    return
  saving.value = true
  error.value = ''
  success.value = ''
  try {
    await adminRequest(`projects/${selectedId.value}`, { method: 'DELETE' })
    projects.value = projects.value.filter((project) => project.id !== selectedId.value)
    editing.value = false
    success.value = 'admin.deleted'
  } catch (failure) {
    await handleFailure(failure)
  } finally {
    saving.value = false
  }
}

async function logout() {
  if (uploading.value || saving.value) return
  if (!canDiscard()) return
  try {
    await adminRequest('logout', { method: 'POST' })
    leavingAfterLogout = true
    await router.replace({ name: 'admin-login' })
  } catch (failure) {
    await handleFailure(failure)
  }
}

function warnBeforeUnload(event) {
  if (!dirty.value) return
  event.preventDefault()
  event.returnValue = ''
}
onBeforeRouteLeave(() => !saving.value && !uploading.value && (leavingAfterLogout || canDiscard()))
onMounted(() => {
  load()
  window.addEventListener('beforeunload', warnBeforeUnload)
})
onUnmounted(() => window.removeEventListener('beforeunload', warnBeforeUnload))
</script>

<template>
  <main class="section">
    <div class="container is-max-desktop">
      <div
        class="is-flex is-justify-content-space-between is-align-items-center is-flex-wrap-wrap mb-6"
        style="gap: 1rem"
      >
        <div>
          <p class="eyebrow mb-3">{{ t('admin.private') }}</p>
          <h1 class="title is-2 mb-0">{{ t('admin.projects') }}</h1>
        </div>
        <button type="button" class="button is-text" :disabled="saving" @click="logout">
          <IconLogout :size="18" class="mr-2" aria-hidden="true" />{{ t('admin.logout') }}
        </button>
      </div>
      <p v-if="success" class="notification is-success is-light" role="status">{{ t(success) }}</p>
      <div v-if="error" class="notification is-danger is-light" role="alert">
        {{ t(error) }}
        <a
          v-if="error === 'admin.expired'"
          href="/admin/login"
          target="_blank"
          rel="noopener"
          class="ml-2"
          >{{ t('admin.login') }}</a
        >
        <button v-if="!editing" type="button" class="button is-small is-text" @click="load">
          {{ t('common.retry') }}
        </button>
      </div>
      <div class="columns is-variable is-6 admin-project-workspace">
        <aside class="column is-one-third">
          <button
            type="button"
            class="button is-primary is-fullwidth mb-5"
            :disabled="saving || loading"
            @click="edit(null)"
          >
            <IconPlus :size="18" class="mr-2" aria-hidden="true" />{{ t('admin.newProject') }}
          </button>
          <p v-if="loading" role="status">{{ t('projects.loading') }}</p>
          <p v-else-if="!error && !projects.length">{{ t('admin.empty') }}</p>
          <ul class="admin-project-list">
            <li v-for="project in projects" :key="project.id">
              <button
                type="button"
                class="admin-project-item"
                :class="{ 'is-active': selectedId === project.id && editing }"
                :disabled="saving"
                @click="edit(project)"
              >
                <span class="has-text-weight-semibold">{{ project.title }}</span>
                <span class="is-size-7">{{
                  project.titleNl ? t('admin.bilingual') : t('admin.englishOnly')
                }}</span>
              </button>
            </li>
          </ul>
        </aside>
        <section class="column">
          <div v-if="!editing" class="box admin-card">
            <h2 class="title is-4">{{ t('admin.editorHeading') }}</h2>
            <p>{{ t('admin.choose') }}</p>
          </div>
          <form v-else class="box admin-card" :aria-busy="saving" @submit.prevent="save">
            <h2 class="title is-4">
              {{ selectedId === null ? t('admin.newProject') : t('admin.editProject') }}
            </h2>
            <div class="tabs is-toggle is-small mb-4">
              <ul>
                <li :class="{ 'is-active': language === 'en' }">
                  <button
                    type="button"
                    class="button is-text"
                    :aria-pressed="language === 'en'"
                    @click="language = 'en'"
                  >
                    English
                  </button>
                </li>
                <li :class="{ 'is-active': language === 'nl' }">
                  <button
                    type="button"
                    class="button is-text"
                    :aria-pressed="language === 'nl'"
                    @click="language = 'nl'"
                  >
                    Nederlands
                  </button>
                </li>
              </ul>
            </div>
            <p class="help mb-5">{{ t('admin.translationHint') }}</p>
            <fieldset :disabled="saving || uploading">
              <legend class="is-sr-only">{{ t('admin.editProject') }}</legend>
              <div v-for="field in fields" :key="fieldKey(field)" class="field">
                <label class="label" :for="'project-' + fieldKey(field)"
                  >{{ t('admin.' + field.key) }}
                  <span class="has-text-weight-normal is-size-7">{{
                    language.toUpperCase()
                  }}</span></label
                >
                <div class="control">
                  <input
                    v-if="!field.rows"
                    :id="'project-' + fieldKey(field)"
                    v-model="form[fieldKey(field)]"
                    class="input"
                    :lang="language"
                    :maxlength="field.max"
                    :required="field.required && language === 'en'"
                    :aria-invalid="errors[fieldKey(field)] ? true : undefined"
                    :aria-describedby="
                      errors[fieldKey(field)] ? fieldKey(field) + '-error' : undefined
                    "
                  />
                  <textarea
                    v-else
                    :id="'project-' + fieldKey(field)"
                    v-model="form[fieldKey(field)]"
                    class="textarea"
                    :lang="language"
                    :rows="field.rows"
                    :maxlength="field.max"
                    :required="field.required && language === 'en'"
                    :aria-invalid="errors[fieldKey(field)] ? true : undefined"
                    :aria-describedby="
                      errors[fieldKey(field)] ? fieldKey(field) + '-error' : undefined
                    "
                  ></textarea>
                </div>
                <p
                  v-if="errors[fieldKey(field)]"
                  :id="fieldKey(field) + '-error'"
                  class="help is-danger"
                >
                  {{ errors[fieldKey(field)] }}
                </p>
              </div>
              <div class="field mt-5">
                <label class="label" for="project-technologies">{{
                  t('common.technologies')
                }}</label>
                <div class="control">
                  <input
                    id="project-technologies"
                    v-model="form.technologiesText"
                    class="input"
                    aria-describedby="technologies-help"
                  />
                </div>
                <p id="technologies-help" class="help">{{ t('admin.technologiesHint') }}</p>
                <p
                  v-if="Object.keys(errors).some((key) => key.startsWith('technologies'))"
                  class="help is-danger"
                >
                  {{ t('admin.technologiesError') }}
                </p>
              </div>
            </fieldset>
            <MediaPicker
              :key="selectedId ?? 'new'"
              v-model="form.images"
              :disabled="saving"
              @busy="uploading = $event"
            />
            <fieldset :disabled="saving || uploading">
              <div class="buttons mt-6">
                <button
                  class="button is-primary"
                  :disabled="saving"
                  :class="{ 'is-loading': saving }"
                >
                  <IconDeviceFloppy :size="18" class="mr-2" aria-hidden="true" />{{
                    t('admin.save')
                  }}
                </button>
                <button
                  v-if="selectedId !== null"
                  type="button"
                  class="button is-danger is-outlined"
                  :disabled="saving"
                  @click="remove"
                >
                  <IconTrash :size="18" class="mr-2" aria-hidden="true" />{{ t('admin.delete') }}
                </button>
              </div>
              <p class="help">{{ t('admin.liveHint') }}</p>
            </fieldset>
          </form>
        </section>
      </div>
    </div>
  </main>
</template>
