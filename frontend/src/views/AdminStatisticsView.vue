<script setup>
import { onMounted, onUnmounted, ref } from 'vue'
import { useI18n } from 'vue-i18n'
import { adminRequest, adminErrorKey } from '../admin-api'
import ReadChart from '../components/ReadChart.vue'

const { t, locale } = useI18n()
const days = ref(7)
const data = ref(null)
const loading = ref(false)
const error = ref('')
let request
let timer
let stopped = false
async function load(page = data.value?.page || 0) {
  clearTimeout(timer)
  request?.abort()
  const current = new AbortController()
  request = current
  loading.value = true
  try {
    const response = await adminRequest(`statistics?days=${days.value}&page=${page}`, {
      signal: current.signal,
    })
    if (stopped || current.signal.aborted) return
    data.value = response
    error.value = ''
  } catch (failure) {
    if (stopped || current.signal.aborted) return
    error.value = adminErrorKey(failure)
    if ([401, 403].includes(failure.status)) return
  } finally {
    if (!current.signal.aborted) loading.value = false
  }
  schedule()
}
function schedule() {
  if (!stopped) timer = setTimeout(() => (document.hidden ? schedule() : load()), 30000)
}
function date(value) {
  return new Intl.DateTimeFormat(locale.value, { dateStyle: 'medium', timeZone: 'UTC' }).format(
    new Date(`${value}T00:00:00Z`),
  )
}
onMounted(() => load())
onUnmounted(() => {
  stopped = true
  clearTimeout(timer)
  request?.abort()
})
</script>

<template>
  <main class="section statistics-page" :aria-busy="loading">
    <div class="container is-max-desktop">
      <p class="eyebrow mb-4">{{ t('admin.workspace') }}</p>
      <h1 class="title is-2">{{ t('analytics.heading') }}</h1>
      <p class="mb-5">{{ t('analytics.description') }}</p>
      <div class="field is-grouped is-grouped-multiline">
        <div class="control">
          <label for="statistics-period" class="is-sr-only">{{ t('analytics.period') }}</label>
          <div class="select">
            <select id="statistics-period" v-model.number="days" @change="load(0)">
              <option :value="7">{{ t('analytics.days', { count: 7 }) }}</option>
              <option :value="30">{{ t('analytics.days', { count: 30 }) }}</option>
            </select>
          </div>
        </div>
        <div class="control">
          <button type="button" class="button" :disabled="loading" @click="load()">
            {{ t('jobs.refresh') }}
          </button>
        </div>
      </div>
      <p class="help mb-5">{{ t('analytics.freshness') }}</p>
      <p v-if="error" role="alert" class="notification is-danger is-light">{{ t(error) }}</p>
      <p v-if="loading && !data" role="status">{{ t('analytics.loading') }}</p>
      <template v-if="data">
        <div class="columns is-mobile">
          <div class="column">
            <div class="box admin-card statistic-total">
              <p class="heading">{{ t('analytics.period') }}</p>
              <p class="title is-3">{{ data.recent }}</p>
            </div>
          </div>
          <div class="column">
            <div class="box admin-card statistic-total">
              <p class="heading">{{ t('analytics.total') }}</p>
              <p class="title is-3">{{ data.total }}</p>
            </div>
          </div>
        </div>
        <section class="box admin-card mt-5" aria-labelledby="read-trend-heading">
          <div class="statistics-heading mb-5">
            <div>
              <p class="eyebrow mb-2">{{ t('analytics.days', { count: days }) }}</p>
              <h2 id="read-trend-heading" class="title is-4 mb-2">{{ t('analytics.trend') }}</h2>
              <p class="is-size-7">{{ t('analytics.utc') }}</p>
            </div>
            <span class="statistics-period-total">{{
              t('analytics.reads', { count: data.recent })
            }}</span>
          </div>
          <ReadChart :daily="data.daily" />
        </section>
        <section class="box admin-card mt-5" aria-labelledby="popular-content-heading">
          <h2 id="popular-content-heading" class="title is-4 mb-2">{{ t('analytics.popular') }}</h2>
          <p class="is-size-7 mb-5">{{ t('analytics.rankingHint') }}</p>
          <p v-if="!data.items.length">{{ t('analytics.empty') }}</p>
          <ol v-else class="statistics-ranking" :start="data.page * 25 + 1">
            <li
              v-for="(item, index) in data.items"
              :key="`${item.type}:${item.id}`"
              class="statistics-ranking-row"
            >
              <span class="statistics-rank" aria-hidden="true">{{
                data.page * 25 + index + 1
              }}</span>
              <div class="statistics-content">
                <span class="is-size-7">{{ t(`analytics.types.${item.type}`) }}</span>
                <h3 class="statistics-content-title">{{ item.title }}</h3>
                <div class="statistics-meter" aria-hidden="true">
                  <span
                    :style="{
                      width: `${(item.recent / Math.max(1, ...data.items.map((row) => row.recent))) * 100}%`,
                    }"
                  ></span>
                </div>
              </div>
              <div class="statistics-count">
                <strong>{{ item.recent }}</strong>
                <span class="is-size-7">{{ t('analytics.periodReads') }}</span>
                <span class="is-size-7">{{
                  t('analytics.allTimeReads', { count: item.total })
                }}</span>
              </div>
            </li>
          </ol>
        </section>
        <div v-if="data.totalPages > 1" class="buttons are-small">
          <button
            class="button"
            :disabled="loading || data.page === 0"
            @click="load(data.page - 1)"
          >
            {{ t('journal.previous') }}
          </button>
          <button
            class="button"
            :disabled="loading || data.page + 1 >= data.totalPages"
            @click="load(data.page + 1)"
          >
            {{ t('journal.next') }}
          </button>
          <span>{{ t('journal.page', { current: data.page + 1, total: data.totalPages }) }}</span>
        </div>
        <details class="box admin-card mt-5 statistics-details">
          <summary>{{ t('analytics.daily') }}</summary>
          <div class="table-container">
            <table class="table is-fullwidth mt-4 statistics-daily-table">
              <caption class="is-sr-only">
                {{
                  t('analytics.daily')
                }}
              </caption>
              <thead>
                <tr>
                  <th scope="col">{{ t('analytics.date') }}</th>
                  <th scope="col">{{ t('analytics.readCount') }}</th>
                </tr>
              </thead>
              <tbody>
                <tr v-for="day in data.daily" :key="day.day">
                  <th scope="row">{{ date(day.day) }}</th>
                  <td>{{ day.reads }}</td>
                </tr>
              </tbody>
            </table>
          </div>
        </details>
        <details class="statistics-details mt-5">
          <summary>{{ t('analytics.method') }}</summary>
          <p class="is-size-7 mt-3">{{ t('analytics.hint') }}</p>
        </details>
      </template>
    </div>
  </main>
</template>

<style scoped>
.statistics-page .admin-card {
  padding: clamp(1.25rem, 3vw, 2rem);
  border-radius: 16px;
}
.statistic-total {
  height: 100%;
}
.statistic-total .heading {
  color: var(--site-muted);
}
.statistic-total .title {
  font-variant-numeric: tabular-nums;
  margin-top: 0.75rem;
}
.statistics-heading {
  display: flex;
  align-items: center;
  justify-content: space-between;
  flex-wrap: wrap;
  gap: 1rem;
}
.statistics-period-total {
  color: var(--site-accent);
  padding: 0.5rem 0.85rem;
  border: 1px solid var(--site-border);
  border-radius: 999px;
  font-size: 0.85rem;
}
.statistics-ranking {
  margin: 0;
  padding: 0;
  list-style: none;
}
.statistics-ranking-row {
  display: grid;
  grid-template-columns: 2rem minmax(0, 1fr) auto;
  align-items: center;
  gap: 1rem;
  padding-block: 1.5rem;
  border-top: 1px solid var(--site-border);
}
.statistics-rank {
  color: var(--site-muted);
  font-variant-numeric: tabular-nums;
}
.statistics-content-title {
  font-weight: 600;
  color: var(--site-text);
  overflow-wrap: anywhere;
  margin: 0.3rem 0 0.8rem;
}
.statistics-count {
  display: flex;
  flex-direction: column;
  align-items: end;
  gap: 0.1rem;
  text-align: right;
  font-variant-numeric: tabular-nums;
}
.statistics-count strong {
  color: var(--site-text);
  font-size: 1.5rem;
}
.statistics-meter {
  height: 5px;
  border-radius: 99px;
  background: var(--site-hover);
  overflow: hidden;
}
.statistics-meter span {
  display: block;
  height: 100%;
  border-radius: inherit;
  background: var(--site-accent);
}
.statistics-details summary {
  cursor: pointer;
  color: var(--site-text);
}
.statistics-daily-table {
  --bulma-table-background-color: transparent;
  --bulma-table-color: var(--site-muted);
  --bulma-table-cell-heading-color: var(--site-text);
  --bulma-table-cell-border-color: var(--site-border);
}
@media (max-width: 480px) {
  .statistics-ranking-row {
    grid-template-columns: 1.25rem minmax(0, 1fr);
    gap: 0.75rem;
  }
  .statistics-count {
    grid-column: 2;
    flex-direction: row;
    flex-wrap: wrap;
    align-items: baseline;
    justify-content: start;
    gap: 0.5rem;
    text-align: left;
  }
  .statistics-count span:last-child {
    flex-basis: 100%;
  }
}
</style>
