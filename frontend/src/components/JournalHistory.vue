<script setup>
import { computed, onMounted, onUnmounted, ref } from 'vue'
import { useI18n } from 'vue-i18n'
import { diffLines } from 'diff'
import { adminRequest, adminErrorKey } from '../admin-api'

const props = defineProps({
  entryId: { type: Number, required: true },
  draft: { type: Object, required: true },
  disabled: Boolean,
  publishedRevisionId: { type: Number, default: null },
  scheduledRevisionId: { type: Number, default: null },
})
const emit = defineEmits(['restore'])
const { t, locale } = useI18n()
const items = ref([])
const page = ref(0)
const pages = ref(0)
const selected = ref(null)
const loading = ref(false)
const error = ref('')
let request
function contentText(content) {
  return ['slug', 'title', 'summary', 'body', 'titleNl', 'summaryNl', 'bodyNl', 'coverId']
    .map((field) => `${field}:\n${content[field] || ''}\n`)
    .join('\n')
}
const changes = computed(() =>
  selected.value
    ? diffLines(
        contentText(selected.value.content),
        contentText({ ...props.draft, coverId: props.draft.images[0]?.id }),
      )
    : [],
)
async function fetchHistory(next = 0, revisionId = null) {
  request?.abort()
  const controller = new AbortController()
  request = controller
  loading.value = true
  error.value = ''
  try {
    const data = await adminRequest(
      `journal/${props.entryId}/revisions${revisionId === null ? `?page=${next}` : `/${revisionId}`}`,
      { signal: AbortSignal.any([controller.signal, AbortSignal.timeout(30000)]) },
    )
    if (revisionId === null) {
      items.value = data.items
      page.value = data.page
      pages.value = data.totalPages
    } else selected.value = data
  } catch (failure) {
    if (!controller.signal.aborted) error.value = adminErrorKey(failure)
  } finally {
    if (request === controller) loading.value = false
  }
}
onMounted(() => fetchHistory())
onUnmounted(() => request?.abort())
</script>

<template>
  <section class="mt-5" :aria-busy="loading">
    <h3 class="title is-5">{{ t('workflow.history') }}</h3>
    <p class="help mb-4">{{ t('workflow.historyHint') }}</p>
    <p v-if="error" class="notification is-danger is-light" role="alert">
      {{ t(error) }}
      <button type="button" class="button is-small" @click="fetchHistory(page)">
        {{ t('common.retry') }}
      </button>
    </p>
    <p v-if="loading" role="status">{{ t('journal.loading') }}</p>
    <div class="buttons are-small">
      <button
        v-for="revision in items"
        :key="revision.id"
        type="button"
        class="button"
        :class="{ 'is-primary': selected?.id === revision.id }"
        :disabled="disabled || loading"
        @click="fetchHistory(page, revision.id)"
      >
        #{{ revision.number }} · {{ revision.author }} ·
        {{ new Date(revision.createdAt).toLocaleString(locale) }}
        <span v-if="revision.id === publishedRevisionId" class="tag is-success ml-2">{{
          t('journal.published')
        }}</span>
        <span v-if="revision.id === scheduledRevisionId" class="tag is-info ml-2">{{
          t('workflow.scheduled')
        }}</span>
      </button>
    </div>
    <div v-if="pages > 1" class="buttons are-small">
      <button
        type="button"
        class="button"
        :disabled="disabled || loading || page === 0"
        @click="fetchHistory(page - 1)"
      >
        {{ t('journal.previous') }}
      </button>
      <button
        type="button"
        class="button"
        :disabled="disabled || loading || page + 1 >= pages"
        @click="fetchHistory(page + 1)"
      >
        {{ t('journal.next') }}
      </button>
    </div>
    <template v-if="selected">
      <h4 class="label">{{ t('workflow.compare', { number: selected.number }) }}</h4>
      <p class="help mb-3">{{ t('workflow.diffHint') }}</p>
      <pre
        class="revision-diff"
      ><span v-for="(change, index) in changes" :key="index" :class="{ added: change.added, removed: change.removed }">{{ change.added ? '+ ' : change.removed ? '− ' : '  ' }}{{ change.value }}</span></pre>
      <button
        type="button"
        class="button mt-3"
        :disabled="disabled || loading"
        @click="emit('restore', selected.id)"
      >
        {{ t('workflow.restore', { number: selected.number }) }}
      </button>
    </template>
  </section>
</template>

<style scoped>
button {
  max-width: 100%;
  overflow-wrap: anywhere;
}
.revision-diff {
  max-height: 420px;
  overflow: auto;
  white-space: pre-wrap;
  overflow-wrap: anywhere;
  background: #f3f6f8;
}
.revision-diff span {
  display: block;
}
.added {
  background: #d4f2df;
  color: #175c31;
}
.removed {
  background: #ffdfdf;
  color: #852525;
}
</style>
