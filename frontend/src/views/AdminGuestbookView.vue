<script setup>
import { computed, onMounted, ref } from 'vue'
import { useI18n } from 'vue-i18n'
import { adminErrorKey, adminRequest } from '../admin-api'

const { t, locale } = useI18n()
const filters = ['', 'PUBLISHED', 'SPAM', 'HIDDEN', 'PENDING']
const filter = ref('')
const entries = ref([])
const page = ref(0)
const totalPages = ref(0)
const loading = ref(true)
const busy = ref(null)
const error = ref('')
const notice = ref('')
const dateFormat = computed(
  () => new Intl.DateTimeFormat(locale.value, { dateStyle: 'medium', timeStyle: 'short' }),
)

async function load(target = page.value) {
  loading.value = true
  error.value = ''
  try {
    const query = new URLSearchParams({ page: target })
    if (filter.value) query.set('status', filter.value)
    const body = await adminRequest(`guestbook?${query}`)
    entries.value = body.items
    page.value = body.page
    totalPages.value = body.totalPages
  } catch (failure) {
    error.value = adminErrorKey(failure)
  } finally {
    loading.value = false
  }
}

function choose(value) {
  filter.value = value
  load(0)
}

// Each change sends the version this screen showed. A 409 means the entry changed
// elsewhere (another tab, or its spam check finished): reload and let the owner decide again.
async function change(entry, action) {
  busy.value = entry.id
  error.value = ''
  notice.value = ''
  try {
    if (action === 'DELETE') {
      if (!window.confirm(t('guestbook.confirmDelete', { name: entry.name }))) return
      await adminRequest(`guestbook/${entry.id}?version=${entry.version}`, { method: 'DELETE' })
      notice.value = 'guestbook.deleted'
    } else {
      await adminRequest(`guestbook/${entry.id}`, {
        method: 'PUT',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ status: action, version: entry.version }),
      })
      notice.value = action === 'HIDDEN' ? 'guestbook.hiddenNotice' : 'guestbook.publishedNotice'
    }
    await load()
  } catch (failure) {
    if (failure.status === 409) {
      error.value =
        failure.details?.code === 'pending'
          ? 'guestbook.stillPending'
          : 'guestbook.changedElsewhere'
      await load()
    } else error.value = adminErrorKey(failure)
  } finally {
    busy.value = null
  }
}

onMounted(() => load(0))
</script>

<template>
  <main class="section">
    <div class="container is-max-desktop">
      <h1 class="title is-2">{{ t('guestbook.adminHeading') }}</h1>
      <p class="mb-5">{{ t('guestbook.adminDescription') }}</p>
      <div class="tabs is-toggle is-small mb-5">
        <ul>
          <li v-for="value in filters" :key="value" :class="{ 'is-active': filter === value }">
            <a
              href="#"
              :aria-current="filter === value ? 'true' : undefined"
              @click.prevent="choose(value)"
              >{{ t(value ? `guestbook.status.${value}` : 'guestbook.all') }}</a
            >
          </li>
        </ul>
      </div>
      <p v-if="notice" role="status" class="notification is-success is-light">{{ t(notice) }}</p>
      <p v-if="error" role="alert" class="notification is-danger is-light">{{ t(error) }}</p>
      <p v-if="loading && !entries.length" role="status">{{ t('guestbook.loading') }}</p>
      <p v-else-if="!entries.length">{{ t('guestbook.adminEmpty') }}</p>
      <ul v-else>
        <li v-for="entry in entries" :key="entry.id" class="box">
          <div class="is-flex is-justify-content-space-between is-flex-wrap-wrap mb-2">
            <p>
              <strong>{{ entry.name }}</strong>
              <span class="has-text-grey ml-2">{{
                dateFormat.format(new Date(entry.createdAt))
              }}</span>
            </p>
            <p>
              <span class="tag" :class="`is-${entry.status.toLowerCase()}`">{{
                t(`guestbook.status.${entry.status}`)
              }}</span>
              <span v-if="entry.checkReason" class="tag is-light ml-1">{{
                t(`guestbook.reason.${entry.checkReason}`)
              }}</span>
            </p>
          </div>
          <p class="guestbook-admin-message mb-4">{{ entry.message }}</p>
          <div class="buttons">
            <button
              v-if="entry.status !== 'PUBLISHED'"
              type="button"
              class="button is-small is-primary"
              :disabled="busy !== null || entry.status === 'PENDING'"
              @click="change(entry, 'PUBLISHED')"
            >
              {{ t('guestbook.publish') }}
            </button>
            <button
              v-if="entry.status === 'PUBLISHED'"
              type="button"
              class="button is-small"
              :disabled="busy !== null"
              @click="change(entry, 'HIDDEN')"
            >
              {{ t('guestbook.hide') }}
            </button>
            <button
              type="button"
              class="button is-small is-danger is-outlined"
              :disabled="busy !== null"
              @click="change(entry, 'DELETE')"
            >
              {{ t('guestbook.delete') }}
            </button>
          </div>
        </li>
      </ul>
      <nav v-if="totalPages > 1" class="pagination mt-5" :aria-label="t('guestbook.pages')">
        <button
          type="button"
          class="pagination-previous"
          :disabled="page === 0 || loading"
          @click="load(page - 1)"
        >
          {{ t('guestbook.newer') }}
        </button>
        <button
          type="button"
          class="pagination-next"
          :disabled="page + 1 >= totalPages || loading"
          @click="load(page + 1)"
        >
          {{ t('guestbook.older') }}
        </button>
      </nav>
    </div>
  </main>
</template>

<style scoped>
.guestbook-admin-message {
  white-space: pre-line;
  overflow-wrap: anywhere;
}
.tag.is-published {
  background: #d8f3dc;
  color: #1b4d2b;
}
.tag.is-spam {
  background: #fde2e4;
  color: #7a1f2b;
}
.tag.is-hidden,
.tag.is-pending {
  background: #ececf3;
  color: #3a3a4a;
}
</style>
