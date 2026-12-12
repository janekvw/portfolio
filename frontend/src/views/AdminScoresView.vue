<script setup>
import { computed, onMounted, ref } from 'vue'
import { useI18n } from 'vue-i18n'
import { adminErrorKey, adminRequest } from '../admin-api'

const { t, locale } = useI18n({ useScope: 'global' })
const scores = ref(null)
const busy = ref(false)
const error = ref('')
const dateFormat = computed(
  () => new Intl.DateTimeFormat(locale.value, { dateStyle: 'medium', timeStyle: 'short' }),
)

async function run(action) {
  busy.value = true
  error.value = ''
  try {
    await action?.()
    scores.value = await adminRequest('scores')
  } catch (failure) {
    error.value = adminErrorKey(failure)
  } finally {
    busy.value = false
  }
}
const label = ({ name, number }) => (number > 1 ? `${name} #${number}` : name)
function remove(entry) {
  if (!window.confirm(t('game.admin.confirm', { name: label(entry), score: entry.score }))) return
  run(() => adminRequest(`scores/${entry.id}`, { method: 'DELETE' }))
}

onMounted(() => run())
</script>

<template>
  <main class="section">
    <div class="container is-max-desktop">
      <h1 class="title is-2">{{ t('game.admin.heading') }}</h1>
      <p class="mb-5">{{ t('game.admin.description') }}</p>
      <p v-if="error" role="alert" class="notification is-danger is-light">{{ t(error) }}</p>
      <p v-if="scores && !scores.length">{{ t('game.scoresEmpty') }}</p>
      <div v-else-if="scores" class="table-container">
        <table class="table is-fullwidth">
          <thead>
            <tr>
              <th>{{ t('game.admin.name') }}</th>
              <th>{{ t('game.admin.score') }}</th>
              <th>{{ t('game.admin.date') }}</th>
              <th></th>
            </tr>
          </thead>
          <tbody>
            <tr v-for="entry in scores" :key="entry.id">
              <td>{{ label(entry) }}</td>
              <td>{{ entry.score }}</td>
              <td>{{ dateFormat.format(new Date(entry.createdAt)) }}</td>
              <td class="has-text-right">
                <button
                  type="button"
                  class="button is-small is-danger is-outlined"
                  :disabled="busy"
                  :aria-label="t('game.admin.deleteNamed', { name: label(entry) })"
                  @click="remove(entry)"
                >
                  {{ t('game.admin.delete') }}
                </button>
              </td>
            </tr>
          </tbody>
        </table>
      </div>
    </div>
  </main>
</template>
